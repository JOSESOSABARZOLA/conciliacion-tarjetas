package com.veris.conciliacion.batch.aplicacion.corrida;

import com.veris.conciliacion.batch.aplicacion.calculo.CalculoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso.AvanceLeido;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.PendientesDelBanco;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.DescripcionDeArchivo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository.CorridaFila;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.TerminoDeControl;
import com.veris.conciliacion.core.puertos.Reloj;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de las corridas. Solo lee. */
@Service
public class CorridaQueryService {

    private static final String COMPLETADA = "COMPLETADA";
    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final String FALLIDA = "FALLIDA";
    private static final String PRIMER_PASO = "PREPARAR";
    private static final String ULTIMO_PASO = "CONTROLAR";
    private static final int CIEN = 100;
    private static final long MILISEGUNDOS = 1000;

    /** La etiqueta de cada paso del job de conciliación, en su orden (D-06). */
    private static final Map<String, String> ETIQUETA_DEL_PASO = Map.of(
            "PREPARAR",
            "Preparar los insumos",
            "NORMALIZAR",
            "Leer los archivos del liquidador",
            "CRUZAR",
            "Cruzar con las cuentas por cobrar",
            "CALCULAR",
            "Calcular comisión, IVA y retención",
            "CLASIFICAR",
            "Clasificar lo no cruzado",
            ULTIMO_PASO,
            "Controlar el cuadre");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CorridaRepository corridas;
    private final BankPackQueryService packs;
    private final IngestaQueryService ingesta;
    private final CalculoQueryService calculos;
    private final AvanceDelPaso avances;
    private final CorteQueryService cortes;
    private final EstadoDeCuentaQueryService estadoDeCuenta;
    private final VoucherQueryService vouchers;
    private final ColaDeCorridas cola;

    public CorridaQueryService(
            CorridaRepository corridas,
            BankPackQueryService packs,
            IngestaQueryService ingesta,
            CalculoQueryService calculos,
            AvanceDelPaso avances,
            CorteQueryService cortes,
            EstadoDeCuentaQueryService estadoDeCuenta,
            VoucherQueryService vouchers,
            ColaDeCorridas cola) {
        this.corridas = corridas;
        this.packs = packs;
        this.ingesta = ingesta;
        this.calculos = calculos;
        this.avances = avances;
        this.cortes = cortes;
        this.estadoDeCuenta = estadoDeCuenta;
        this.vouchers = vouchers;
        this.cola = cola;
    }

    /**
     * Las tres etapas de un corte (AP-293; contrato 0.20.0-borrador).
     *
     * @param preparada hay una preparación completada y ningún archivo validado del corte espera la suya
     * @param archivosSinPreparar los archivos validados del corte, o de una corrida que falló, que esperan su preparación
     * @param bancoListo el corte está preparado, hay estado de cuenta y ninguna liquidación espera una decisión
     * @param faltaEstadoDeCuenta el banco no está listo porque ningún estado de cuenta cargado trae créditos en las fechas
     *     del corte (AP-411)
     * @param liquidacionesPorDecidir las liquidaciones sin pagar por cruzar, propuestas o con otro monto (AP-295: varias
     *     acreditaciones no cuenta)
     * @param liquidacionesPorRevisar las que tienen varias acreditaciones posibles: no frenan la etapa 3 (AP-296)
     * @param conciliada hay una conciliación completada después de la última preparación
     * @param valesEsperandoBanco los vales del corte de liquidaciones que el banco todavía no pagó
     */
    public record EtapasDelCorte(
            boolean preparada,
            int archivosSinPreparar,
            boolean bancoListo,
            boolean faltaEstadoDeCuenta,
            int liquidacionesPorDecidir,
            int liquidacionesPorRevisar,
            boolean conciliada,
            long valesEsperandoBanco) {

        /** Por qué el banco no está listo, o vacío si no le falta nada. */
        public Optional<String> pendienteDelBanco() {
            if (faltaEstadoDeCuenta) {
                return Optional.of("Falta cargar el estado de cuenta: ninguno trae créditos en las fechas del corte");
            }
            return liquidacionesPorDecidir == 0
                    ? Optional.empty()
                    : Optional.of(liquidacionesPorDecidir
                            + " liquidaciones del corte esperan una decisión frente al estado de cuenta");
        }
    }

    @Transactional(readOnly = true)
    public EtapasDelCorte etapas(long corteId) {
        int sinPreparar = cortes.porId(corteId)
                .map(corte -> ingesta.insumosDelCorte(corte.bancoId(), corteId).size())
                .orElse(0);
        Optional<Long> preparacion = corridas.ultimaCompletadaDeTipo(corteId, TipoDeCorrida.PREPARACION.name());
        boolean preparada = preparacion.isPresent() && sinPreparar == 0;
        PendientesDelBanco delBanco = estadoDeCuenta.pendientesDelBanco(corteId);
        int porDecidir = delBanco.porDecidir();
        boolean conciliada = preparacion
                .flatMap(ultima -> corridas.ultimaCompletadaDeTipo(corteId, TipoDeCorrida.CONCILIACION.name())
                        .map(conciliacion -> conciliacion > ultima))
                .orElse(false);
        return new EtapasDelCorte(
                preparada,
                sinPreparar,
                preparada && !delBanco.faltaEstadoDeCuenta() && porDecidir == 0,
                delBanco.faltaEstadoDeCuenta(),
                porDecidir,
                delBanco.porRevisar(),
                conciliada,
                vouchers.esperandoAlBanco(corteId));
    }

    /** Los insumos de la conciliación del corte: los archivos que ya se prepararon (AP-293). */
    @Transactional(readOnly = true)
    public List<Long> archivosPreparados(long corteId) {
        return corridas.archivosPreparados(corteId);
    }

    /**
     * Lo que se selló en una corrida, para sus pasos.
     *
     * @param pack el pack sellado, que tiene que seguir desplegado
     * @param cargaReporteId vacío en la preparación, que no lleva el reporte del ERP (AP-293)
     * @param insumos los archivos que concilia
     */
    public record CorridaSellada(
            long id,
            long bancoId,
            PackDesplegado pack,
            Long cargaReporteId,
            long corteId,
            String estado,
            List<Long> insumos,
            long creadaPor) {}

    /**
     * @throws IllegalStateException si la corrida no existe o el pack sellado ya no está desplegado: la corrida se
     *     ejecuta con su pack o no se ejecuta (DOC-013 §3.1.6)
     */
    @Transactional(readOnly = true)
    public CorridaSellada sellada(long corridaId) {
        CorridaFila corrida = corridas.porId(corridaId)
                .orElseThrow(() -> new IllegalStateException("No existe la corrida " + corridaId));
        PackDesplegado pack = packs.porId(corrida.bankPackId())
                .orElseThrow(() -> new IllegalStateException("La corrida " + corridaId + " se selló con el pack "
                        + corrida.bankPackId() + ", que ya no está desplegado"));
        return new CorridaSellada(
                corrida.id(),
                corrida.bancoId(),
                pack,
                corrida.cargaReporteId(),
                corrida.corteId(),
                corrida.estado(),
                corridas.archivos(corridaId),
                corrida.creadaPor());
    }

    /** La última corrida completada de un corte y si cuadra su ecuación de control (DEC-007). */
    public record UltimaCorrida(long id, boolean cuadra) {}

    /** De ella depende poder exportar el corte (CA-024-02). */
    @Transactional(readOnly = true)
    public Optional<UltimaCorrida> ultimaCompletada(long corteId) {
        return corridas.ultimaCompletada(corteId).map(corrida -> new UltimaCorrida(corrida.id(), corrida.cuadra()));
    }

    @Transactional(readOnly = true)
    public boolean hayEnEjecucion(long corteId) {
        return corridas.hayEnEjecucion(corteId);
    }

    @Transactional(readOnly = true)
    public Optional<String> estado(long corridaId) {
        return corridas.porId(corridaId).map(CorridaFila::estado);
    }

    /**
     * Lo que guardó la corrida al terminar (versión 1 de {@code corridas.resultados}): cada término de la ecuación en
     * registros y en monto, si cuadra, la diferencia y los avisos.
     */
    public record ResultadosDeCorrida(
            Map<String, Long> conteos,
            Map<String, Money> montos,
            boolean cuadraConteo,
            boolean cuadraMonto,
            long diferenciaConteo,
            Money diferenciaMonto,
            List<String> avisos) {

        /** La clave de todos los vales de la corrida en {@code conteos} y {@code montos}, junto a los términos. */
        public static final String TOTAL = "total";

        public boolean cuadra() {
            return cuadraConteo && cuadraMonto;
        }

        public long conteo(String termino) {
            return conteos.getOrDefault(termino, 0L);
        }

        public Money monto(String termino) {
            return montos.getOrDefault(termino, Money.CERO);
        }
    }

    /** Una corrida con su sello, sus fechas, su resultado si terminó, el desglose de cálculos y sus insumos. */
    public record DetalleDeCorrida(
            long id,
            long bancoId,
            long corteId,
            String tipo,
            Long corridaOrigenId,
            String estado,
            String packVersion,
            String gitCommit,
            Long parametrosVersionId,
            String parametrosHash,
            OffsetDateTime iniciadaAt,
            OffsetDateTime finalizadaAt,
            Optional<ResultadosDeCorrida> resultados,
            Map<String, Money> desglose,
            List<DescripcionDeArchivo> insumos) {}

    @Transactional(readOnly = true)
    public Optional<DetalleDeCorrida> detalle(long corridaId) {
        return corridas.detalle(corridaId)
                .map(corrida -> new DetalleDeCorrida(
                        corrida.id(),
                        corrida.bancoId(),
                        corrida.corteId(),
                        corrida.tipo(),
                        corrida.corridaOrigenId(),
                        corrida.estado(),
                        corrida.packVersion(),
                        corrida.gitCommit(),
                        corrida.parametrosVersionId(),
                        corrida.parametrosHash(),
                        corrida.iniciadaAt(),
                        corrida.finalizadaAt(),
                        resultados(corrida.resultados()),
                        calculos.totalesPorConcepto(corrida.id()),
                        ingesta.descripciones(corridas.archivos(corrida.id()))));
    }

    /**
     * El avance de una corrida (Progreso, AP-221): el paso en curso o el último, cuántos elementos lleva de cuántos y,
     * si falló, por qué.
     *
     * @param porcentaje lo procesado sobre el total del paso, hacia abajo; 100 si el paso o la corrida terminaron
     * @param etaSegundos lo que falta del paso al ritmo que lleva; vacío si no está en ejecución o no procesó nada
     * @param error el motivo del fallo, solo si la corrida falló
     * @param enCola su turno, solo si espera porque ya corren todas las que se permiten a la vez (AP-391)
     */
    public record ProgresoDeCorrida(
            long corridaId,
            String estado,
            String paso,
            String pasoEtiqueta,
            int procesados,
            int total,
            int porcentaje,
            Optional<Integer> etaSegundos,
            OffsetDateTime iniciadaAt,
            OffsetDateTime actualizadoAt,
            Optional<String> error,
            Optional<ColaDeCorridas.Turno> enCola) {}

    @Transactional(readOnly = true)
    public Optional<ProgresoDeCorrida> progreso(long corridaId) {
        return corridas.detalle(corridaId).map(corrida -> {
            Optional<AvanceLeido> avance =
                    corridas.porId(corridaId).map(CorridaFila::jobInstanceId).flatMap(avances::leer);
            String paso = avance.map(AvanceLeido::paso).orElse(PRIMER_PASO);
            int total = avance.map(AvanceLeido::total).orElse(0);
            boolean terminada = COMPLETADA.equals(corrida.estado());
            boolean pasoTerminado =
                    terminada || avance.map(AvanceLeido::terminado).orElse(false);
            int procesados =
                    pasoTerminado ? total : avance.map(AvanceLeido::procesados).orElse(0);
            OffsetDateTime actualizado = Optional.ofNullable(corrida.finalizadaAt())
                    .or(() ->
                            avance.flatMap(AvanceLeido::actualizado).map(instante -> instante.atOffset(ZoneOffset.UTC)))
                    .orElse(corrida.iniciadaAt());
            return new ProgresoDeCorrida(
                    corrida.id(),
                    corrida.estado(),
                    paso,
                    ETIQUETA_DEL_PASO.getOrDefault(paso, paso),
                    procesados,
                    total,
                    porcentaje(procesados, total, pasoTerminado),
                    EN_EJECUCION.equals(corrida.estado()) && !pasoTerminado
                            ? avance.flatMap(CorridaQueryService::eta)
                            : Optional.empty(),
                    corrida.iniciadaAt(),
                    actualizado,
                    FALLIDA.equals(corrida.estado()) ? motivoDelFallo(corrida.resultados()) : Optional.empty(),
                    EN_EJECUCION.equals(corrida.estado()) ? cola.turno(corridaId) : Optional.empty());
        });
    }

    /** Su turno si la corrida espera porque ya corren todas las que se permiten a la vez (AP-391). */
    public Optional<ColaDeCorridas.Turno> turno(long corridaId) {
        return cola.turno(corridaId);
    }

    /** Hacia abajo, para no mostrar 100 antes de terminar (AP-221). */
    static int porcentaje(int procesados, int total, boolean terminado) {
        if (terminado) {
            return CIEN;
        }
        if (total <= 0) {
            return 0;
        }
        return (int) Math.min(CIEN - 1L, (long) procesados * CIEN / total);
    }

    /** Extrapolación lineal del paso: lo que tardó lo procesado, repartido sobre lo que falta. */
    static Optional<Integer> eta(AvanceLeido avance) {
        if (avance.procesados() <= 0
                || avance.inicio().isEmpty()
                || avance.actualizado().isEmpty()) {
            return Optional.empty();
        }
        long transcurrido = Duration.between(
                        avance.inicio().get(), avance.actualizado().get())
                .toMillis();
        long faltan = Math.max(0, avance.total() - avance.procesados());
        return Optional.of((int) (transcurrido * faltan / avance.procesados() / MILISEGUNDOS));
    }

    /** Lo que {@link CorridaService#fallar} guardó en los resultados de la corrida. */
    private static Optional<String> motivoDelFallo(String resultados) {
        if (resultados == null) {
            return Optional.empty();
        }
        JsonNode motivo = JSON.readTree(resultados).path("motivo_fallo");
        return motivo.isString() ? Optional.of(motivo.stringValue()) : Optional.empty();
    }

    /** Una corrida en una lista (CorridaResumen, AP-220): si cuadra y su cruce, solo si terminó. */
    public record CorridaResumida(
            long id,
            long bancoId,
            long corteId,
            String tipo,
            String estado,
            OffsetDateTime iniciadaAt,
            Optional<OffsetDateTime> finalizadaAt,
            Optional<Boolean> cuadra,
            Optional<BigDecimal> pctCruce) {}

    /** Los filtros de la lista; el período es un mes de inicio en el huso de Ecuador. */
    public record FiltrosDeCorridas(
            Optional<Long> bancoId,
            Optional<Long> corteId,
            Optional<String> tipo,
            Optional<String> estado,
            Optional<YearMonth> periodo) {}

    public record PaginaDeCorridas(
            List<CorridaResumida> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    /** Las corridas de un corte, de la más reciente a la más antigua (historial de SCR-006). */
    @Transactional(readOnly = true)
    public List<CorridaResumida> delCorte(long corteId) {
        return lista(
                        new FiltrosDeCorridas(
                                Optional.empty(),
                                Optional.of(corteId),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty()),
                        true,
                        0,
                        Integer.MAX_VALUE)
                .contenido();
    }

    @Transactional(readOnly = true)
    public PaginaDeCorridas lista(FiltrosDeCorridas filtros, boolean recientesPrimero, int pagina, int tamano) {
        CorridaRepository.FiltrosDeCorridas sql = new CorridaRepository.FiltrosDeCorridas(
                filtros.bancoId().orElse(null),
                filtros.corteId().orElse(null),
                filtros.tipo().orElse(null),
                filtros.estado().orElse(null),
                filtros.periodo()
                        .map(mes ->
                                mes.atDay(1).atStartOfDay(Reloj.ZONA_NEGOCIO).toOffsetDateTime())
                        .orElse(null),
                filtros.periodo()
                        .map(mes -> mes.plusMonths(1)
                                .atDay(1)
                                .atStartOfDay(Reloj.ZONA_NEGOCIO)
                                .toOffsetDateTime())
                        .orElse(null));
        long total = corridas.contar(sql);
        long desde = (long) pagina * tamano;
        List<CorridaResumida> contenido = desde >= total
                ? List.of()
                : corridas.lista(sql, recientesPrimero, (int) desde, tamano).stream()
                        .map(CorridaQueryService::resumida)
                        .toList();
        int paginas = tamano == Integer.MAX_VALUE ? 1 : (int) ((total + tamano - 1) / tamano);
        return new PaginaDeCorridas(contenido, pagina, tamano, total, paginas);
    }

    /** El porcentaje de vales conciliados sobre el total de la corrida, si tiene vales. */
    public static Optional<BigDecimal> pctCruce(ResultadosDeCorrida resultados) {
        return PorcentajeDeCruce.de(
                resultados.conteo(TerminoDeControl.CONCILIADAS.clave()), resultados.conteo(ResultadosDeCorrida.TOTAL));
    }

    private static CorridaResumida resumida(CorridaRepository.CorridaListada fila) {
        Optional<ResultadosDeCorrida> resultados =
                COMPLETADA.equals(fila.estado()) ? resultados(fila.resultados()) : Optional.empty();
        return new CorridaResumida(
                fila.id(),
                fila.bancoId(),
                fila.corteId(),
                fila.tipo(),
                fila.estado(),
                fila.iniciadaAt(),
                Optional.ofNullable(fila.finalizadaAt()),
                resultados.map(ResultadosDeCorrida::cuadra),
                resultados.flatMap(CorridaQueryService::pctCruce));
    }

    /** Las corridas que usó cada archivo, como insumo o como carga del reporte del ERP, en orden. */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> corridasDeArchivos(Collection<Long> archivoIds) {
        Map<Long, List<Long>> porArchivo = new HashMap<>();
        corridas.usosDeArchivos(archivoIds)
                .forEach(uso -> porArchivo
                        .computeIfAbsent(uso.archivoId(), id -> new ArrayList<>())
                        .add(uso.corridaId()));
        return porArchivo;
    }

    /** Si alguno de los archivos lo usó una corrida completada: su resultado está sellado (AP-219). */
    @Transactional(readOnly = true)
    public boolean algunoEnCorridaCompletada(Collection<Long> archivoIds) {
        return corridas.usosDeArchivos(archivoIds).stream().anyMatch(uso -> COMPLETADA.equals(uso.estado()));
    }

    /** La última corrida de un corte, en cualquier estado. */
    public record UltimaDelCorte(long id, String estado) {}

    @Transactional(readOnly = true)
    public Optional<UltimaDelCorte> ultimaDelCorte(long corteId) {
        return corridas.ultimaDelCorte(corteId).map(corrida -> new UltimaDelCorte(corrida.id(), corrida.estado()));
    }

    /** Solo una corrida completada tiene sus términos; la fallida guarda otra cosa. */
    private static Optional<ResultadosDeCorrida> resultados(String texto) {
        if (texto == null) {
            return Optional.empty();
        }
        JsonNode json = JSON.readTree(texto);
        if (!json.path("conteos").isObject()) {
            return Optional.empty();
        }
        Map<String, Long> conteos = new LinkedHashMap<>();
        json.path("conteos")
                .properties()
                .forEach(termino ->
                        conteos.put(termino.getKey(), termino.getValue().asLong()));
        Map<String, Money> montos = new LinkedHashMap<>();
        json.path("montos")
                .properties()
                .forEach(termino ->
                        montos.put(termino.getKey(), Money.de(termino.getValue().stringValue())));
        List<String> avisos = new ArrayList<>();
        json.path("avisos").forEach(aviso -> avisos.add(aviso.stringValue()));
        return Optional.of(new ResultadosDeCorrida(
                conteos,
                montos,
                json.path("cuadra_conteo").asBoolean(),
                json.path("cuadra_monto").asBoolean(),
                json.path("diferencia").path("conteo").asLong(),
                Money.de(json.path("diferencia").path("monto").stringValue()),
                List.copyOf(avisos)));
    }
}
