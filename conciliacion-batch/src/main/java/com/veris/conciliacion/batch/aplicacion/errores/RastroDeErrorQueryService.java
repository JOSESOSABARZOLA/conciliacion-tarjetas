package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.DatosDelCruce;
import com.veris.conciliacion.batch.aplicacion.errores.CausaDeErrorQueryService.CausaDelError;
import com.veris.conciliacion.batch.aplicacion.errores.CausaDeErrorQueryService.Explicacion;
import com.veris.conciliacion.batch.aplicacion.ingesta.ColumnasNormalizadas;
import com.veris.conciliacion.batch.aplicacion.ingesta.LecturaDeExcel;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.ArchivoFila;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.ComplementoFila;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.ErrorDelValeFila;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.ErrorYVale;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.EventoFila;
import com.veris.conciliacion.batch.persistencia.errores.RastroDeErrorRepository.PartidaFila;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * El rastro de un error de la bandeja (OPA-081; HU-040, HU-051; AP-276): de dónde viene su vale, con qué lo buscó el
 * motor, qué encontró y qué se ha hecho con él, para que la analista lo resuelva. Lo que el Excel de errores añade a
 * cada error (OPA-048). Y, para el detalle de un voucher (OPA-086; AP-302), su registro tal como llegó y los errores que
 * tuvo con su historia.
 */
@Service
public class RastroDeErrorQueryService {

    /** D-T1: cuántas cuentas por cobrar parecidas se dan para un error sin registro. */
    static final int MAXIMO_DE_PARECIDAS = 10;

    private static final String REPROCESADO = "ERROR_REPROCESADO";
    private static final String DESCARTADO = "ERROR_DESCARTADO";
    private static final String EN_INVESTIGACION = "ERROR_EN_INVESTIGACION";
    private static final String IGNORAR = "ignorar";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RastroDeErrorRepository rastros;
    private final CorridaQueryService corridas;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final CausaDeErrorQueryService causas;

    public RastroDeErrorQueryService(
            RastroDeErrorRepository rastros,
            CorridaQueryService corridas,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            CausaDeErrorQueryService causas) {
        this.rastros = rastros;
        this.corridas = corridas;
        this.catalogos = catalogos;
        this.packs = packs;
        this.causas = causas;
    }

    public record Rastro(
            ErrorDelRastro error,
            OrigenDelVale origen,
            BusquedaDelMotor busqueda,
            Optional<ComparacionConAx> comparacion,
            List<CuentaPorCobrar> candidatas,
            List<CuentaPorCobrar> parecidas,
            List<Hecho> historia) {}

    /**
     * El vale de un error sin registro junto a las cuentas por cobrar que explican su causa (AP-405). Las llaves del vale
     * van normalizadas, como se compararon.
     */
    public record ComparacionConAx(
            String causa,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            Money valor,
            List<CuentaPorCobrar> cuentas) {}

    public record ErrorDelRastro(
            long errorId,
            String estado,
            String motivo,
            String etiqueta,
            String quePaso,
            String queHacer,
            OffsetDateTime abiertoAt,
            Optional<Long> corridaId,
            int intentosReproceso) {}

    public record Archivo(long archivoId, String nombre, OffsetDateTime recibidoAt, String origen) {}

    /** Una columna del registro tal como llegó, con el campo del motor al que va, o vacío si no va a ninguno. */
    public record Columna(String columna, Optional<String> campo, String valor) {}

    public record OrigenDelVale(
            long transaccionId,
            Archivo archivo,
            Optional<Archivo> entrega,
            Optional<Integer> fila,
            String liquidacion,
            List<Columna> recibido) {}

    public record Nivel(String nivel, List<String> llaves, boolean conConfirmacion) {}

    public record BusquedaDelMotor(
            Optional<Long> corridaId, Optional<String> packVersion, Optional<Archivo> reporteAx, List<Nivel> niveles) {}

    /** Una cuenta por cobrar, con las llaves como están en AX y lo que no coincide con el vale. */
    public record CuentaPorCobrar(
            long partidaId,
            String asiento,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            Money valor,
            String perfil,
            List<String> noCoinciden,
            boolean cruzadaConOtroVale) {}

    /** Algo que pasó con el error o con su vale; sin quién, lo hizo el motor. */
    public record Hecho(OffsetDateTime fecha, Optional<String> quien, String accion, Optional<String> detalle) {}

    /** Un error de un vale, con su motivo en palabras de la analista (OPA-086). */
    public record ErrorDelVale(long errorId, String estado, String motivo, String etiqueta, boolean abierto) {}

    /**
     * Los errores que tuvo un vale, del primero al último, y lo que pasó con cada uno: su apertura y su auditoría (OPA-086;
     * AP-302). Los cruces del vale no van aquí: los cuenta su detalle.
     */
    public record ErroresDelVale(List<ErrorDelVale> errores, List<Hecho> historia) {}

    /**
     * Lo que el Excel de errores añade a un error (OPA-048; AP-276).
     *
     * @param candidatas las cuentas por cobrar candidatas, «asiento (importe)» separadas por «; »
     * @param ultimaAccion la última acción de la auditoría sobre el error, con quién y cuándo
     */
    public record Complemento(
            LocalDate fecha,
            String liquidacion,
            String archivo,
            Optional<Integer> fila,
            Optional<String> candidatas,
            Optional<Long> corridaId,
            OffsetDateTime abiertoAt,
            int intentosReproceso,
            Optional<Hecho> ultimaAccion) {}

    @Transactional(readOnly = true)
    public Optional<Rastro> rastro(long errorId) {
        return rastros.errorYVale(errorId).map(this::rastroDe);
    }

    @Transactional(readOnly = true)
    public ErroresDelVale erroresDelVale(long transaccionId) {
        Map<String, String> etiquetas = catalogos.etiquetasDeMotivos();
        List<ErrorDelVale> errores = new ArrayList<>();
        List<Hecho> historia = new ArrayList<>();
        for (ErrorDelValeFila fila : rastros.erroresDelVale(transaccionId)) {
            String etiqueta = etiquetas.getOrDefault(fila.motivo(), fila.motivo());
            errores.add(new ErrorDelVale(fila.id(), fila.estado(), fila.motivo(), etiqueta, fila.abierto()));
            historia.add(apertura(fila.abiertoAt(), fila.corridaId(), Optional.of(etiqueta)));
            rastros.eventos(fila.id()).forEach(evento -> historia.add(hecho(evento)));
        }
        return new ErroresDelVale(List.copyOf(errores), List.copyOf(historia));
    }

    /**
     * El registro de un vale tal como llegó, en el orden del layout del pack con que se normalizó (OPA-086); si ese pack
     * ya no está desplegado, en el orden de sus columnas.
     */
    @Transactional(readOnly = true)
    public List<Columna> comoLlego(String raw, String nombreDelArchivo, long bankPackId) {
        return recibido(raw, nombreDelArchivo, packs.porId(bankPackId));
    }

    /** Lo que el Excel de errores añade a cada error del corte, por id del error. */
    @Transactional(readOnly = true)
    public Map<Long, Complemento> complementosDelCorte(long corteId) {
        Map<Long, Complemento> complementos = new LinkedHashMap<>();
        for (ComplementoFila fila : rastros.complementosDelCorte(corteId)) {
            complementos.put(
                    fila.errorId(),
                    new Complemento(
                            fila.fecha(),
                            fila.liquidacion(),
                            fila.archivo(),
                            Optional.ofNullable(fila.fila()),
                            Optional.ofNullable(fila.candidatas()),
                            Optional.ofNullable(fila.corridaId()),
                            fila.abiertoAt(),
                            fila.intentosReproceso(),
                            Optional.ofNullable(fila.ultimaAccion())
                                    .map(accion -> new Hecho(
                                            fila.ultimaFecha(),
                                            Optional.ofNullable(fila.ultimaQuien()),
                                            accion,
                                            Optional.empty()))));
        }
        return complementos;
    }

    private Rastro rastroDe(ErrorYVale error) {
        List<EventoFila> eventos = rastros.eventos(error.id());
        Optional<Long> corridaDeBusqueda = ultimaCorrida(error, eventos);
        Optional<PackDesplegado> pack = corridaDeBusqueda.flatMap(this::pack);
        Optional<RastroDeErrorRepository.CorridaFila> corrida = corridaDeBusqueda.flatMap(rastros::corrida);
        List<Long> idsCandidatas = idsDeCandidatas(error.candidatos());
        List<CuentaPorCobrar> candidatas = rastros.partidas(idsCandidatas, error.transaccionId()).stream()
                .map(partida -> cuentaPorCobrar(partida, error))
                .toList();
        List<CuentaPorCobrar> parecidas = CausaDeErrorQueryService.SIN_REGISTRO.equals(error.motivo())
                ? corrida.flatMap(RastroDeErrorRepository.CorridaFila::reporteAx)
                        .map(carga -> rastros
                                .parecidas(
                                        carga.id(),
                                        error.lote(),
                                        error.voucher(),
                                        idsCandidatas,
                                        error.transaccionId(),
                                        MAXIMO_DE_PARECIDAS)
                                .stream()
                                .map(partida -> cuentaPorCobrar(partida, error))
                                .toList())
                        .orElse(List.of())
                : List.of();
        Optional<CausaDelError> causa = CausaDeErrorQueryService.aplica(error.motivo(), error.estado())
                ? Optional.ofNullable(causas.causas(error.corteId(), List.of(error.transaccionId()))
                        .get(error.transaccionId()))
                : Optional.empty();
        Optional<Explicacion> explicacion = causa.flatMap(CausaDelError::explicacion);
        return new Rastro(
                new ErrorDelRastro(
                        error.id(),
                        error.estado(),
                        error.motivo(),
                        explicacion
                                .map(Explicacion::etiqueta)
                                .orElseGet(() ->
                                        catalogos.etiquetasDeMotivos().getOrDefault(error.motivo(), error.motivo())),
                        explicacion.map(Explicacion::quePaso).orElse(error.detalle()),
                        explicacion
                                .map(Explicacion::queHacer)
                                .orElseGet(() -> ErrorConciliacionQueryService.accionSugerida(error.motivo())),
                        error.abiertoAt(),
                        Optional.ofNullable(error.corridaId()),
                        error.intentosReproceso()),
                new OrigenDelVale(
                        error.transaccionId(),
                        archivo(error.archivo()),
                        error.entrega().map(RastroDeErrorQueryService::archivo),
                        Optional.ofNullable(error.fila()),
                        error.liquidacion(),
                        recibido(error.raw(), error.archivo().nombre(), pack)),
                new BusquedaDelMotor(
                        corridaDeBusqueda,
                        corrida.map(RastroDeErrorRepository.CorridaFila::packVersion),
                        corrida.flatMap(RastroDeErrorRepository.CorridaFila::reporteAx)
                                .map(RastroDeErrorQueryService::archivo),
                        pack.map(desplegado -> desplegado.pack().nivelesDeCruce().stream()
                                        .map(nivel ->
                                                new Nivel(nivel.id(), nivel.llaves(), nivel.requiereConfirmacion()))
                                        .toList())
                                .orElse(List.of())),
                causa.flatMap(suya -> comparacion(suya, error)),
                candidatas,
                parecidas,
                historia(error, eventos));
    }

    /** El vale junto a las cuentas por cobrar de su causa, en el orden de ella; nada si no hay ninguna parecida. */
    private Optional<ComparacionConAx> comparacion(CausaDelError causa, ErrorYVale error) {
        if (causa.cuentas().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ComparacionConAx(
                causa.causa().name(),
                error.lote(),
                error.voucher(),
                error.autorizacion(),
                error.fecha(),
                Money.exacto(error.valor()),
                rastros.partidas(causa.cuentas(), error.transaccionId()).stream()
                        .map(partida -> cuentaPorCobrar(partida, error))
                        .sorted(Comparator.comparingInt(
                                cuenta -> causa.cuentas().indexOf(cuenta.partidaId())))
                        .toList()));
    }

    /** La última corrida que clasificó el error: la de su último reproceso o, si no tuvo, la que lo abrió. */
    private static Optional<Long> ultimaCorrida(ErrorYVale error, List<EventoFila> eventos) {
        Optional<Long> deReproceso = eventos.stream()
                .filter(evento -> REPROCESADO.equals(evento.accion()))
                .map(evento -> contexto(evento.contexto()).get("corrida_id"))
                .filter(Objects::nonNull)
                .map(Long::valueOf)
                .reduce((primera, ultima) -> ultima);
        return deReproceso.or(() -> Optional.ofNullable(error.corridaId()));
    }

    /** El pack sellado en la corrida; si ya no está desplegado, el rastro va sin los niveles ni los campos. */
    private Optional<PackDesplegado> pack(long corridaId) {
        try {
            return Optional.of(corridas.sellada(corridaId).pack());
        } catch (IllegalStateException sinPack) {
            return Optional.empty();
        }
    }

    /** El registro tal como llegó, en el orden del layout; las columnas que el layout no nombra, al final. */
    private static List<Columna> recibido(String registro, String nombreDelArchivo, Optional<PackDesplegado> pack) {
        Map<String, String> raw = contexto(registro);
        Optional<LayoutDelPack> layout = pack.flatMap(desplegado -> layout(desplegado, nombreDelArchivo));
        List<Columna> columnas = new ArrayList<>();
        layout.ifPresent(delPack -> delPack.campos()
                .forEach(campo -> campo.columna()
                        .filter(raw::containsKey)
                        .ifPresent(columna -> columnas.add(new Columna(columna, campoDe(campo), raw.get(columna))))));
        List<String> nombradas = columnas.stream().map(Columna::columna).toList();
        raw.keySet().stream()
                .filter(columna -> !nombradas.contains(columna))
                .sorted()
                .forEach(columna -> columnas.add(new Columna(columna, Optional.empty(), raw.get(columna))));
        return columnas;
    }

    private static Optional<LayoutDelPack> layout(PackDesplegado pack, String nombre) {
        try {
            return Optional.of(LecturaDeExcel.layoutDeLiquidacion(pack, nombre));
        } catch (LecturaNoValida sinLayout) {
            return Optional.empty();
        }
    }

    private static Optional<String> campoDe(CampoDelLayout campo) {
        return IGNORAR.equals(campo.destino()) ? Optional.empty() : Optional.of(campo.destino());
    }

    private static CuentaPorCobrar cuentaPorCobrar(PartidaFila partida, ErrorYVale vale) {
        List<String> noCoinciden = new DatosDelCruce(
                        vale.lote(), vale.voucher(), vale.autorizacion(), vale.fecha(), vale.valor())
                .noCoincidenCon(new DatosDelCruce(
                        partida.lote(), partida.voucher(), partida.autorizacion(), partida.fecha(), partida.valor()));
        return new CuentaPorCobrar(
                partida.id(),
                partida.asiento(),
                partida.loteOriginal(),
                partida.voucherOriginal(),
                partida.autorizacionOriginal(),
                partida.fecha(),
                Money.exacto(partida.valor()),
                partida.perfil(),
                List.copyOf(noCoinciden),
                partida.cruzadaConOtroVale());
    }

    /** La historia: la apertura, la auditoría del error, los cruces rechazados y el cruce que lo resolvió. */
    private List<Hecho> historia(ErrorYVale error, List<EventoFila> eventos) {
        List<Hecho> historia = new ArrayList<>();
        historia.add(apertura(error.abiertoAt(), error.corridaId(), Optional.empty()));
        eventos.forEach(evento -> historia.add(hecho(evento)));
        rastros.rechazos(error.transaccionId())
                .forEach(rechazo -> historia.add(new Hecho(
                        rechazo.fecha(),
                        Optional.ofNullable(rechazo.quien()),
                        "Rechazó el cruce propuesto",
                        Optional.of("Con el asiento " + Objects.requireNonNullElse(rechazo.asiento(), "—")
                                + Optional.ofNullable(rechazo.motivo())
                                        .map(motivo -> ": " + motivo)
                                        .orElse("")))));
        if (error.resueltoMatchId() != null && error.resueltoAt() != null) {
            historia.add(new Hecho(
                    error.resueltoAt(),
                    Optional.ofNullable(error.resueltoPor()).flatMap(rastros::nombre),
                    "Quedó cruzado",
                    rastros.asientoDelCruce(error.resueltoMatchId()).map(asiento -> "Con el asiento " + asiento)));
        }
        historia.sort(Comparator.comparing(Hecho::fecha));
        return historia;
    }

    private static Hecho apertura(OffsetDateTime abiertoAt, Long corridaId, Optional<String> detalle) {
        return new Hecho(
                abiertoAt,
                Optional.empty(),
                corridaId == null ? "Abierto" : "Abierto por la corrida " + corridaId,
                detalle);
    }

    private Hecho hecho(EventoFila evento) {
        return new Hecho(evento.fecha(), Optional.ofNullable(evento.quien()), evento.descripcion(), detalleDe(evento));
    }

    private Optional<String> detalleDe(EventoFila evento) {
        Map<String, String> contexto = contexto(evento.contexto());
        return switch (evento.accion()) {
            case REPROCESADO -> Optional.ofNullable(contexto.get("corrida_id")).map(corrida -> "Corrida " + corrida);
            case DESCARTADO -> Optional.ofNullable(contexto.get("justificacion"));
            case EN_INVESTIGACION ->
                Optional.ofNullable(contexto.get("asignado_a"))
                        .map(Long::valueOf)
                        .flatMap(rastros::nombre)
                        .map(nombre -> "Asignado a " + nombre);
            default -> Optional.empty();
        };
    }

    private static Archivo archivo(ArchivoFila fila) {
        return new Archivo(fila.id(), fila.nombre(), fila.recibidoAt(), fila.origen());
    }

    private static List<Long> idsDeCandidatas(String candidatos) {
        if (candidatos == null) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        JSON.readTree(candidatos)
                .forEach(candidata -> ids.add(candidata.get("partida_erp_id").asLong()));
        return List.copyOf(ids);
    }

    /**
     * Un objeto JSON de textos (el registro original o el contexto de la auditoría), en el orden en que viene; un valor
     * nulo queda nulo.
     */
    private static Map<String, String> contexto(String json) {
        return ColumnasNormalizadas.textos(json);
    }
}
