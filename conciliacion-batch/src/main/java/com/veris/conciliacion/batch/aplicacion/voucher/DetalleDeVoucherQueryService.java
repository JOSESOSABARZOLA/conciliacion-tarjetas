package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Archivo;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.ErrorDelVale;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.ErroresDelVale;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Hecho;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.OrigenDelVale;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.ColumnasNormalizadas;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.persistencia.voucher.DetalleDeVoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.DetalleDeVoucherRepository.ArchivoFila;
import com.veris.conciliacion.batch.persistencia.voucher.DetalleDeVoucherRepository.CruceFila;
import com.veris.conciliacion.batch.persistencia.voucher.DetalleDeVoucherRepository.SobranteFila;
import com.veris.conciliacion.batch.persistencia.voucher.DetalleDeVoucherRepository.ValeFila;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.canonical.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El detalle de un voucher (SCR-007; OPA-086; HU-051; AP-302): contra qué cruzó, con qué regla y qué le pasó. Reúne lo
 * que ya saben otras áreas, sin calcular nada: el registro como llegó y sus errores los da el rastro, y el documento del
 * ERP, la exportación.
 */
@Service
public class DetalleDeVoucherQueryService {

    private static final Set<String> VIVOS = Set.of("PROPUESTO", "CONFIRMADO");
    private static final String MANUAL = "MANUAL";
    private static final String DEBIL = "DEBIL";

    private final DetalleDeVoucherRepository detalles;
    private final RastroDeErrorQueryService rastros;
    private final ExportacionQueryService exportaciones;
    private final BankPackQueryService packs;

    public DetalleDeVoucherQueryService(
            DetalleDeVoucherRepository detalles,
            RastroDeErrorQueryService rastros,
            ExportacionQueryService exportaciones,
            BankPackQueryService packs) {
        this.detalles = detalles;
        this.rastros = rastros;
        this.exportaciones = exportaciones;
        this.packs = packs;
    }

    /** El vale normalizado; los textos son nulos si el archivo del liquidador no los trae. */
    public record Vale(
            long transaccionId,
            long corteId,
            long bancoId,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            String marca,
            LocalDate fecha,
            Money valor,
            String estado,
            boolean esRechazo) {}

    /** Un campo que cambió al normalizar o al reclasificar; el transformado es nulo si no se guarda como dato del vale. */
    public record Cambio(String campo, String original, String transformado) {}

    /** La cuenta por cobrar del cruce, con las llaves como están en el ERP. */
    public record CuentaPorCobrar(
            long partidaId,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            Money valor,
            String asiento,
            String perfil) {}

    public record Cruce(
            long matchId,
            String tipo,
            String estado,
            String regla,
            Optional<Long> corridaId,
            CuentaPorCobrar cuentaPorCobrar,
            Money diferenciaValor,
            Optional<String> confirmadoPor,
            Optional<OffsetDateTime> confirmadoAt) {}

    /** Un cálculo vigente; la tasa es nula si el valor viene en el archivo. */
    public record Calculo(
            String concepto,
            Money base,
            Optional<BigDecimal> tasa,
            Money valor,
            String regla,
            long corridaId,
            String packVersion) {}

    public record Sobrante(long sobranteId, String estado, Money valor) {}

    public record Detalle(
            Vale vale,
            OrigenDelVale origen,
            List<Cambio> cambios,
            Optional<Cruce> cruce,
            List<Calculo> calculos,
            Optional<ErrorDelVale> error,
            Optional<Sobrante> sobrante,
            Optional<String> documentoDelErp,
            List<Hecho> historia) {}

    @Transactional(readOnly = true)
    public Optional<Detalle> detalle(long transaccionId) {
        return detalles.vale(transaccionId).map(this::detalleDe);
    }

    private Detalle detalleDe(ValeFila vale) {
        List<CruceFila> cruces = detalles.cruces(vale.id());
        Optional<SobranteFila> sobrante = detalles.sobrante(vale.id());
        ErroresDelVale errores = rastros.erroresDelVale(vale.id());
        return new Detalle(
                new Vale(
                        vale.id(),
                        vale.corteId(),
                        vale.bancoId(),
                        vale.liquidacion(),
                        vale.lote(),
                        vale.voucher(),
                        vale.autorizacion(),
                        vale.marcaReclasificada() != null ? vale.marcaReclasificada() : vale.marca(),
                        vale.fecha(),
                        Money.exacto(vale.valor()),
                        vale.estado(),
                        vale.esRechazo()),
                new OrigenDelVale(
                        vale.id(),
                        archivo(vale.archivo()),
                        vale.entrega().map(DetalleDeVoucherQueryService::archivo),
                        Optional.ofNullable(vale.fila()),
                        vale.liquidacion(),
                        rastros.comoLlego(vale.raw(), vale.archivo().nombre(), vale.bankPackId())),
                cambios(vale),
                cruces.stream()
                        .filter(cruce -> VIVOS.contains(cruce.estado()))
                        .findFirst()
                        .map(DetalleDeVoucherQueryService::cruce),
                detalles.calculos(vale.id()).stream()
                        .map(calculo -> new Calculo(
                                calculo.concepto(),
                                Money.exacto(calculo.base()),
                                Optional.ofNullable(calculo.tasa()),
                                Money.exacto(calculo.valor()),
                                calculo.regla(),
                                calculo.corridaId(),
                                calculo.packVersion()))
                        .toList(),
                errorDelVale(errores.errores()),
                sobrante.map(fila -> new Sobrante(fila.id(), fila.estado(), Money.exacto(fila.valor()))),
                Optional.ofNullable(
                        exportaciones.documentosDelErp(List.of(vale.id())).get(vale.id())),
                historia(vale, errores, cruces, sobrante));
    }

    /**
     * Lo que cambió: cada campo que una transformación del pack cambió (RB-7), con el valor que quedó en el vale, y la
     * reclasificación de la marca o del liquidador (PMD-05).
     */
    private List<Cambio> cambios(ValeFila vale) {
        Map<String, String> columnas = ColumnasNormalizadas.textos(vale.columnas());
        Optional<CamposCanonicos> campos =
                packs.comun().flatMap(comun -> comun.pack().camposCanonicos());
        List<Cambio> cambios = new ArrayList<>();
        ColumnasNormalizadas.textos(vale.valoresOriginales()).forEach((campo, original) -> {
            String columna =
                    campos.map(canonicos -> canonicos.columnaFisica(campo)).orElse(campo);
            String transformado = VoucherRepository.COLUMNAS_CANONICAS.contains(columna) ? columnas.get(columna) : null;
            cambios.add(new Cambio(campo, original, transformado));
        });
        if (vale.marcaReclasificada() != null && !vale.marcaReclasificada().equals(vale.marca())) {
            cambios.add(new Cambio("marca", vale.marca(), vale.marcaReclasificada()));
        }
        if (vale.bancoReclasificado() != null) {
            cambios.add(new Cambio("liquidador", vale.banco(), vale.bancoReclasificado()));
        }
        return List.copyOf(cambios);
    }

    /** El error abierto del vale o, si no tiene, el último. */
    private static Optional<ErrorDelVale> errorDelVale(List<ErrorDelVale> errores) {
        return errores.stream()
                .filter(ErrorDelVale::abierto)
                .findFirst()
                .or(() -> errores.isEmpty() ? Optional.empty() : Optional.of(errores.getLast()));
    }

    private static Cruce cruce(CruceFila fila) {
        var partida = fila.partida();
        return new Cruce(
                fila.id(),
                fila.tipo(),
                fila.estado(),
                fila.regla(),
                Optional.ofNullable(fila.corridaId()),
                new CuentaPorCobrar(
                        partida.id(),
                        partida.lote(),
                        partida.voucher(),
                        partida.autorizacion(),
                        partida.fecha(),
                        Money.exacto(partida.valor()),
                        partida.asiento(),
                        partida.perfil()),
                Money.exacto(fila.diferenciaValor()),
                Optional.ofNullable(fila.confirmadoPor()),
                Optional.ofNullable(fila.confirmadoAt()));
    }

    /** La historia: la recepción, los errores con su auditoría, los cruces y el sobrante, en orden. */
    private List<Hecho> historia(
            ValeFila vale, ErroresDelVale errores, List<CruceFila> cruces, Optional<SobranteFila> sobrante) {
        List<Hecho> historia = new ArrayList<>();
        historia.add(new Hecho(
                vale.archivo().recibidoAt(),
                Optional.empty(),
                "Recibido",
                Optional.of("En el archivo " + vale.archivo().nombre()
                        + Optional.ofNullable(vale.fila())
                                .map(fila -> ", fila " + fila)
                                .orElse(""))));
        historia.addAll(errores.historia());
        cruces.forEach(cruce -> historia.addAll(hechosDelCruce(cruce)));
        sobrante.ifPresent(fila -> {
            historia.add(new Hecho(
                    fila.creadoAt(),
                    Optional.empty(),
                    fila.corridaId() == null
                            ? "Registrado como sobrante"
                            : "Registrado como sobrante por la corrida " + fila.corridaId(),
                    Optional.empty()));
            detalles.eventosDelSobrante(fila.id())
                    .forEach(evento -> historia.add(new Hecho(
                            evento.fecha(),
                            Optional.ofNullable(evento.quien()),
                            evento.descripcion(),
                            Optional.empty())));
        });
        historia.sort(Comparator.comparing(Hecho::fecha));
        return List.copyOf(historia);
    }

    private static List<Hecho> hechosDelCruce(CruceFila cruce) {
        String conElAsiento =
                "Con el asiento " + Objects.requireNonNullElse(cruce.partida().asiento(), "—");
        String conLaRegla = conElAsiento + " (" + cruce.regla() + ")";
        List<Hecho> hechos = new ArrayList<>();
        if (MANUAL.equals(cruce.tipo())) {
            hechos.add(new Hecho(
                    cruce.creadoAt(),
                    Optional.ofNullable(cruce.confirmadoPor()),
                    "Cruzado por una persona",
                    Optional.of(conLaRegla)));
        } else {
            String accion = DEBIL.equals(cruce.tipo()) ? "Propuesto por la corrida " : "Cruzado por la corrida ";
            hechos.add(
                    new Hecho(cruce.creadoAt(), Optional.empty(), accion + cruce.corridaId(), Optional.of(conLaRegla)));
            if (cruce.confirmadoAt() != null) {
                hechos.add(new Hecho(
                        cruce.confirmadoAt(),
                        Optional.ofNullable(cruce.confirmadoPor()),
                        "Confirmó el cruce",
                        Optional.of(conElAsiento)));
            }
        }
        if (cruce.rechazadoAt() != null) {
            hechos.add(new Hecho(
                    cruce.rechazadoAt(),
                    Optional.ofNullable(cruce.rechazadoPor()),
                    "Rechazó el cruce propuesto",
                    Optional.of(conElAsiento
                            + Optional.ofNullable(cruce.motivoDelRechazo())
                                    .map(motivo -> ": " + motivo)
                                    .orElse(""))));
        }
        if (cruce.deshechoAt() != null) {
            hechos.add(new Hecho(
                    cruce.deshechoAt(),
                    Optional.ofNullable(cruce.deshechoPor()),
                    "Deshizo el cruce",
                    Optional.of(conElAsiento)));
        }
        return hechos;
    }

    private static Archivo archivo(ArchivoFila fila) {
        return new Archivo(fila.id(), fila.nombre(), fila.recibidoAt(), fila.origen());
    }
}
