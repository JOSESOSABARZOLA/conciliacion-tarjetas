package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService.LiquidacionParaBanco;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository.CruceFila;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las liquidaciones de un corte frente al estado de cuenta del banco receptor (SCR-011; RIP-03; HU-041). Solo lee. La
 * regla es provisional (AP-226): cada liquidación busca los créditos con sus 5 últimos dígitos (DIN-11) y compara el
 * monto con lo que deposita el liquidador: el valor a pagar de sus vales sin rechazados, menos sus retenciones de IVA
 * y de renta (DIN-12, DIN-15; AP-260). Tolerancia cero (AP-277): una diferencia, aunque sea de un centavo, la decide
 * una persona, y el semáforo dice qué necesita cada liquidación.
 */
@Service
public class EstadoDeCuentaQueryService {

    /**
     * Cuántos días después del fin del corte puede llegar su pago: la fecha de pago se corre por feriados (DIN-13) y el
     * corte de fin de mes se paga el mes siguiente (DIN-18). Provisional (AP-226).
     */
    static final int DIAS_DE_PAGO = 35;

    private static final String CONFIRMADO = "CONFIRMADO";
    private static final String PROPUESTO = "PROPUESTO";
    private static final String RECHAZADO = "RECHAZADO";

    /** Cómo está una liquidación frente al estado de cuenta (contrato 0.17.0-borrador). */
    public enum Resultado {
        PROPUESTA,
        CONFIRMADA,
        /** Conciliada con una diferencia que aceptó una persona, con su justificación (AP-277). */
        CONFIRMADA_CON_DIFERENCIA,
        RECHAZADA,
        POR_CRUZAR,
        CON_DIFERENCIA,
        COLISION,
        SIN_ACREDITACION,
        PENDIENTE_LEGITIMO
    }

    /** Qué necesita una liquidación frente al estado de cuenta (AP-277). */
    public enum Semaforo {
        /** Cuadra al centavo, o una persona aceptó su diferencia. */
        VERDE,
        /** Una persona debe decidir: otro monto, o varias acreditaciones posibles. */
        AMARILLO,
        /** Falta el pago: sin acreditación, o se rechazó la única posible. */
        ROJO,
        /** Pendiente legítimo de fin de mes: nada que hacer por ahora. */
        GRIS
    }

    /** De dónde sale la fecha de pago que se muestra de una liquidación (AP-285). */
    public enum OrigenFechaPago {
        /** La fecha de la acreditación confirmada en el estado de cuenta del banco receptor. */
        ESTADO_DE_CUENTA,
        /** La que declara el liquidador en el registro de inicio de su archivo. */
        LIQUIDADOR
    }

    /** La fecha de pago que se muestra de una liquidación, con su origen (AP-285). Solo informativa. */
    public record FechaDePago(LocalDate fecha, OrigenFechaPago origen) {}

    /**
     * Una liquidación del corte frente al estado de cuenta.
     *
     * @param fechaPagoReal la de la acreditación confirmada (DIN-13)
     * @param fechaPagoDelLiquidador la que declara su archivo (AP-285)
     * @param numeroLiquidacion5d los 5 últimos dígitos del número, con los que busca su crédito (DIN-11)
     * @param sumas las de sus vales sin rechazados ni anulados, como la tabla dinámica de la analista (AP-286)
     */
    public record LineaDeLiquidacion(
            long liquidacionId,
            long bancoId,
            Optional<String> numeroLiquidacion,
            Optional<LocalDate> fechaCorte,
            Money valorEsperado,
            Optional<MovimientoBancario> acreditacion,
            Optional<Money> diferencia,
            Resultado resultado,
            Optional<Long> cruceBancarioId,
            Optional<LocalDate> fechaPagoReal,
            Optional<LocalDate> fechaPagoDelLiquidador,
            Optional<String> numeroLiquidacion5d,
            SumasDeLiquidacion sumas) {

        /**
         * La fecha de pago que se muestra (AP-285): primero, la de la acreditación confirmada; si no la hay, la del
         * liquidador. No interviene en el resultado ni en el semáforo.
         */
        public Optional<FechaDePago> fechaDePago() {
            return fechaPagoReal
                    .map(fecha -> new FechaDePago(fecha, OrigenFechaPago.ESTADO_DE_CUENTA))
                    .or(() -> fechaPagoDelLiquidador.map(fecha -> new FechaDePago(fecha, OrigenFechaPago.LIQUIDADOR)));
        }

        /** Si el monto acreditado difiere de lo esperado, aunque sea un centavo. */
        public boolean conDiferencia() {
            return diferencia.filter(monto -> !monto.esCero()).isPresent();
        }

        public Semaforo semaforo() {
            return switch (resultado) {
                case CONFIRMADA, CONFIRMADA_CON_DIFERENCIA, POR_CRUZAR -> Semaforo.VERDE;
                case PROPUESTA -> conDiferencia() ? Semaforo.AMARILLO : Semaforo.VERDE;
                case CON_DIFERENCIA, COLISION -> Semaforo.AMARILLO;
                case SIN_ACREDITACION, RECHAZADA -> Semaforo.ROJO;
                case PENDIENTE_LEGITIMO -> Semaforo.GRIS;
            };
        }
    }

    /**
     * El control de la analista para todo el corte (AP-286): la suma de lo que se esperaba frente a la suma de lo
     * acreditado, y aparte los créditos que no corresponden a ninguna liquidación. Un total que cuadra puede esconder
     * diferencias que se compensan entre liquidaciones: esas las muestra el semáforo de cada una.
     *
     * @param acreditado la suma de la acreditación de cada liquidación, salvo la de una RECHAZADA: una persona dijo que
     *     ese crédito no es su pago
     * @param sumas las sumas de los vales de todas las liquidaciones, con la misma regla que cada una: la fila de
     *     totales de SCR-011 y del libro de cuadre (AP-287)
     */
    public record Totales(
            Money valorEsperado,
            Money acreditado,
            int creditosSinLiquidacion,
            Money montoSinLiquidacion,
            SumasDeLiquidacion sumas) {

        public Money diferencia() {
            return acreditado.menos(valorEsperado);
        }

        public boolean cuadra() {
            return diferencia().esCero();
        }

        static Totales de(List<LineaDeLiquidacion> lineas, List<MovimientoBancario> sinLiquidacion) {
            Money esperado = Money.CERO;
            Money acreditado = Money.CERO;
            SumasDeLiquidacion sumas = SumasDeLiquidacion.SIN_VALES;
            for (LineaDeLiquidacion linea : lineas) {
                esperado = esperado.mas(linea.valorEsperado());
                sumas = sumas.mas(linea.sumas());
                if (linea.resultado() != Resultado.RECHAZADA) {
                    acreditado = acreditado.mas(
                            linea.acreditacion().map(MovimientoBancario::valor).orElse(Money.CERO));
                }
            }
            Money sinLiquidar = Money.CERO;
            for (MovimientoBancario credito : sinLiquidacion) {
                sinLiquidar = sinLiquidar.mas(credito.valor());
            }
            return new Totales(esperado, acreditado, sinLiquidacion.size(), sinLiquidar, sumas);
        }
    }

    /**
     * Los resultados que esperan una decisión de una persona: por cruzar, propuesta o con otro monto. Mientras una
     * liquidación del corte esté en uno de ellos, el banco no está listo y no se concilia con las cuentas por cobrar
     * (AP-293, D-O1). Las demás ya tienen la suya: pagada, rechazada, sin acreditación o pendiente de fin de mes.
     *
     * <p>Varias acreditaciones posibles ({@link Resultado#COLISION}) no espera una decisión: ninguna acción del panel la
     * resuelve todavía, y bloquearía el corte entero. Sus vales esperan al banco, como los de una liquidación sin pago,
     * y la liquidación sigue en amarillo (AP-295).
     */
    public static final Set<Resultado> POR_DECIDIR =
            EnumSet.of(Resultado.POR_CRUZAR, Resultado.PROPUESTA, Resultado.CON_DIFERENCIA);

    private static final String PAGADA = "CONCILIADA_BANCO";

    /**
     * Cuántas liquidaciones hay en cada resultado y de cada color, y los totales del corte.
     *
     * @param porDecidir las liquidaciones sin pagar que esperan una decisión ({@link #POR_DECIDIR})
     */
    public record Resumen(
            Map<Resultado, Integer> porResultado, Map<Semaforo, Integer> porSemaforo, Totales totales, int porDecidir) {

        /** El banco está listo: ninguna liquidación espera una decisión (AP-293, D-O1). */
        public boolean bancoListo() {
            return porDecidir == 0;
        }

        public int de(Resultado resultado) {
            return porResultado.getOrDefault(resultado, 0);
        }

        public int de(Semaforo semaforo) {
            return porSemaforo.getOrDefault(semaforo, 0);
        }
    }

    /**
     * La vista del corte: el resumen, las liquidaciones y los créditos que no corresponden a ninguna de ellas.
     *
     * @param creditosDelPeriodo todos los créditos en las fechas del corte y los días de pago siguientes, para el libro de
     *     cuadre (AP-286)
     */
    public record Vista(
            Resumen resumen,
            List<LineaDeLiquidacion> liquidaciones,
            List<MovimientoBancario> sinLiquidacion,
            List<MovimientoBancario> creditosDelPeriodo) {}

    /**
     * Lo que el libro de cuadre necesita del estado de cuenta, además de la vista del corte (AP-291).
     *
     * @param movimientos todos los movimientos del liquidador en los estados de cuenta cargados, créditos y débitos
     * @param tomados los movimientos con un cruce propuesto o confirmado con una liquidación de cualquier corte
     * @param textos por cruce del corte, la justificación de la diferencia aceptada o el motivo del rechazo
     */
    public record MovimientosDelLibro(
            List<MovimientoBancario> movimientos, Set<Long> tomados, Map<Long, String> textos) {}

    private final CorteQueryService cortes;
    private final LiquidacionQueryService liquidaciones;
    private final VoucherQueryService vouchers;
    private final IngestaQueryService ingesta;
    private final CruceBancarioRepository cruces;

    public EstadoDeCuentaQueryService(
            CorteQueryService cortes,
            LiquidacionQueryService liquidaciones,
            VoucherQueryService vouchers,
            IngestaQueryService ingesta,
            CruceBancarioRepository cruces) {
        this.cortes = cortes;
        this.liquidaciones = liquidaciones;
        this.vouchers = vouchers;
        this.ingesta = ingesta;
        this.cruces = cruces;
    }

    /** Los movimientos del estado de cuenta para el libro de cuadre del corte de la vista (AP-291). */
    @Transactional(readOnly = true)
    public MovimientosDelLibro movimientosDelLibro(Vista vista) {
        List<MovimientoBancario> movimientos = ingesta.movimientosDelEstadoDeCuenta();
        Set<Long> tomados = cruces.liquidacionDelCruceVivo(
                        movimientos.stream().map(MovimientoBancario::id).toList())
                .keySet();
        List<Long> delCorte = vista.liquidaciones().stream()
                .flatMap(linea -> linea.cruceBancarioId().stream())
                .toList();
        return new MovimientosDelLibro(
                movimientos, Set.copyOf(tomados), Map.copyOf(cruces.textoDeLaDecision(delCorte)));
    }

    /** @return vacío si el corte no existe */
    @Transactional(readOnly = true)
    public Optional<Vista> vista(long corteId) {
        return cortes.porId(corteId).map(this::vista);
    }

    /** Cuántas liquidaciones del corte esperan una decisión frente al estado de cuenta (AP-293, D-O1). */
    @Transactional(readOnly = true)
    public int liquidacionesPorDecidir(long corteId) {
        return vista(corteId).map(vista -> vista.resumen().porDecidir()).orElse(0);
    }

    private Vista vista(CorteDeBanco corte) {
        List<LiquidacionParaBanco> delCorte = liquidaciones.paraBanco(corte.id());
        List<Long> ids = delCorte.stream().map(LiquidacionParaBanco::id).toList();
        Map<Long, SumasDeLiquidacion> sumas = vouchers.sumasPorLiquidacion(ids);
        Map<Long, List<CruceFila>> crucesPorLiquidacion =
                cruces.deLiquidaciones(ids).stream().collect(Collectors.groupingBy(CruceFila::liquidacionId));
        List<MovimientoBancario> creditos =
                ingesta.creditosEntre(corte.fechaDesde(), corte.fechaHasta().plusDays(DIAS_DE_PAGO));
        Map<Long, MovimientoBancario> porId = new HashMap<>();
        creditos.forEach(credito -> porId.put(credito.id(), credito));
        Set<Long> deCruces = crucesPorLiquidacion.values().stream()
                .flatMap(List::stream)
                .map(CruceFila::partidaId)
                .filter(partida -> !porId.containsKey(partida))
                .collect(Collectors.toSet());
        ingesta.movimientosBancarios(deCruces).forEach(movimiento -> porId.put(movimiento.id(), movimiento));
        Map<Long, Long> tomados = cruces.liquidacionDelCruceVivo(
                creditos.stream().map(MovimientoBancario::id).toList());
        Map<String, List<MovimientoBancario>> porCincoDigitos = creditos.stream()
                .filter(credito -> credito.liquidacion5d() != null)
                .collect(Collectors.groupingBy(MovimientoBancario::liquidacion5d));

        List<LineaDeLiquidacion> cadaUna = new ArrayList<>();
        for (LiquidacionParaBanco liquidacion : delCorte) {
            cadaUna.add(linea(
                    liquidacion,
                    sumas.getOrDefault(liquidacion.id(), SumasDeLiquidacion.SIN_VALES),
                    crucesPorLiquidacion.getOrDefault(liquidacion.id(), List.of()),
                    porCincoDigitos,
                    tomados,
                    porId));
        }
        List<LineaDeLiquidacion> lineas = conCreditosCompartidosEnColision(cadaUna);
        Set<String> cincoDigitosDelCorte = delCorte.stream()
                .map(LiquidacionParaBanco::numeroLiquidacion5d)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> usados = new HashSet<>(tomados.keySet());
        List<MovimientoBancario> sinLiquidacion = creditos.stream()
                .filter(credito -> !usados.contains(credito.id()))
                .filter(credito -> !cincoDigitosDelCorte.contains(credito.liquidacion5d()))
                .toList();
        Map<Resultado, Integer> porResultado = new EnumMap<>(Resultado.class);
        Map<Semaforo, Integer> porSemaforo = new EnumMap<>(Semaforo.class);
        lineas.forEach(linea -> {
            porResultado.merge(linea.resultado(), 1, Integer::sum);
            porSemaforo.merge(linea.semaforo(), 1, Integer::sum);
        });
        Set<Long> pagadas = delCorte.stream()
                .filter(liquidacion -> PAGADA.equals(liquidacion.estado()))
                .map(LiquidacionParaBanco::id)
                .collect(Collectors.toSet());
        int porDecidir = (int) lineas.stream()
                .filter(linea -> POR_DECIDIR.contains(linea.resultado()))
                .filter(linea -> !pagadas.contains(linea.liquidacionId()))
                .count();
        return new Vista(
                new Resumen(porResultado, porSemaforo, Totales.de(lineas, sinLiquidacion), porDecidir),
                lineas,
                sinLiquidacion,
                creditos);
    }

    private static LineaDeLiquidacion linea(
            LiquidacionParaBanco liquidacion,
            SumasDeLiquidacion sumas,
            List<CruceFila> susCruces,
            Map<String, List<MovimientoBancario>> porCincoDigitos,
            Map<Long, Long> tomados,
            Map<Long, MovimientoBancario> movimientos) {
        Money esperado = sumas.depositoEsperado();
        Optional<CruceFila> vivo = susCruces.stream()
                .filter(cruce -> PROPUESTO.equals(cruce.estado()) || CONFIRMADO.equals(cruce.estado()))
                .reduce((primero, segundo) -> segundo);
        if (vivo.isPresent()) {
            Optional<MovimientoBancario> acreditacion =
                    Optional.ofNullable(movimientos.get(vivo.get().partidaId()));
            return new LineaDeLiquidacion(
                    liquidacion.id(),
                    liquidacion.bancoId(),
                    Optional.ofNullable(liquidacion.numeroLiquidacion()),
                    Optional.ofNullable(liquidacion.fechaCorte()),
                    esperado,
                    acreditacion,
                    acreditacion.map(credito -> credito.valor().menos(esperado)),
                    resultadoDelVivo(vivo.get()),
                    Optional.of(vivo.get().id()),
                    Optional.ofNullable(liquidacion.fechaPagoReal()),
                    Optional.ofNullable(liquidacion.fechaPagoDelLiquidador()),
                    Optional.ofNullable(liquidacion.numeroLiquidacion5d()),
                    sumas);
        }
        List<MovimientoBancario> candidatos = Optional.ofNullable(liquidacion.numeroLiquidacion5d())
                .map(cinco -> porCincoDigitos.getOrDefault(cinco, List.of()))
                .orElse(List.of())
                .stream()
                .filter(credito -> !tomados.containsKey(credito.id()))
                .toList();
        if (candidatos.isEmpty()) {
            return sinCruce(
                    liquidacion,
                    esperado,
                    sumas,
                    pendienteLegitima(liquidacion) ? Resultado.PENDIENTE_LEGITIMO : Resultado.SIN_ACREDITACION);
        }
        if (candidatos.size() > 1) {
            return sinCruce(liquidacion, esperado, sumas, Resultado.COLISION);
        }
        MovimientoBancario credito = candidatos.getFirst();
        Money diferencia = credito.valor().menos(esperado);
        Optional<CruceFila> rechazado = susCruces.stream()
                .filter(cruce -> RECHAZADO.equals(cruce.estado()) && cruce.partidaId() == credito.id())
                .reduce((primero, segundo) -> segundo);
        Resultado resultado = rechazado.isPresent()
                ? Resultado.RECHAZADA
                : diferencia.esCero() ? Resultado.POR_CRUZAR : Resultado.CON_DIFERENCIA;
        return new LineaDeLiquidacion(
                liquidacion.id(),
                liquidacion.bancoId(),
                Optional.ofNullable(liquidacion.numeroLiquidacion()),
                Optional.ofNullable(liquidacion.fechaCorte()),
                esperado,
                Optional.of(credito),
                Optional.of(diferencia),
                resultado,
                rechazado.map(CruceFila::id),
                Optional.ofNullable(liquidacion.fechaPagoReal()),
                Optional.ofNullable(liquidacion.fechaPagoDelLiquidador()),
                Optional.ofNullable(liquidacion.numeroLiquidacion5d()),
                sumas);
    }

    /**
     * Un crédito que es el único candidato de más de una liquidación, con sus 5 dígitos, con el mismo monto o con otro, no
     * se asigna a ninguna: todas quedan en colisión, igual que una liquidación con varios créditos (CA-041-03). Si no, el
     * primer cruce propuesto tomaría el crédito y el segundo chocaría con el de la base, que no deja usarlo dos veces
     * (RC-01, AP-245; AP-277).
     */
    static List<LineaDeLiquidacion> conCreditosCompartidosEnColision(List<LineaDeLiquidacion> lineas) {
        Map<Long, Long> liquidacionesPorCredito = lineas.stream()
                .filter(EstadoDeCuentaQueryService::porProponer)
                .collect(Collectors.groupingBy(EstadoDeCuentaQueryService::creditoDe, Collectors.counting()));
        return lineas.stream()
                .map(linea -> porProponer(linea) && liquidacionesPorCredito.get(creditoDe(linea)) > 1
                        ? enColision(linea)
                        : linea)
                .toList();
    }

    /** Las que tienen un único crédito sin cruce: con el mismo monto o con otro (AP-277). */
    static boolean porProponer(LineaDeLiquidacion linea) {
        return linea.resultado() == Resultado.POR_CRUZAR || linea.resultado() == Resultado.CON_DIFERENCIA;
    }

    /** Un cruce confirmado con una diferencia, la que se propuso y una persona aceptó, es CONFIRMADA_CON_DIFERENCIA. */
    private static Resultado resultadoDelVivo(CruceFila vivo) {
        if (!CONFIRMADO.equals(vivo.estado())) {
            return Resultado.PROPUESTA;
        }
        return vivo.diferencia() != null && vivo.diferencia().signum() != 0
                ? Resultado.CONFIRMADA_CON_DIFERENCIA
                : Resultado.CONFIRMADA;
    }

    private static long creditoDe(LineaDeLiquidacion linea) {
        return linea.acreditacion().orElseThrow().id();
    }

    private static LineaDeLiquidacion enColision(LineaDeLiquidacion linea) {
        return new LineaDeLiquidacion(
                linea.liquidacionId(),
                linea.bancoId(),
                linea.numeroLiquidacion(),
                linea.fechaCorte(),
                linea.valorEsperado(),
                Optional.empty(),
                Optional.empty(),
                Resultado.COLISION,
                Optional.empty(),
                linea.fechaPagoReal(),
                linea.fechaPagoDelLiquidador(),
                linea.numeroLiquidacion5d(),
                linea.sumas());
    }

    private static LineaDeLiquidacion sinCruce(
            LiquidacionParaBanco liquidacion, Money esperado, SumasDeLiquidacion sumas, Resultado resultado) {
        return new LineaDeLiquidacion(
                liquidacion.id(),
                liquidacion.bancoId(),
                Optional.ofNullable(liquidacion.numeroLiquidacion()),
                Optional.ofNullable(liquidacion.fechaCorte()),
                esperado,
                Optional.empty(),
                Optional.empty(),
                resultado,
                Optional.empty(),
                Optional.ofNullable(liquidacion.fechaPagoReal()),
                Optional.ofNullable(liquidacion.fechaPagoDelLiquidador()),
                Optional.ofNullable(liquidacion.numeroLiquidacion5d()),
                sumas);
    }

    /** DIN-18 provisional (AP-226, hasta Q-113): el corte de la liquidación cae el último día de su mes. */
    static boolean pendienteLegitima(LiquidacionParaBanco liquidacion) {
        LocalDate corte = liquidacion.fechaCorte();
        return corte != null && corte.equals(corte.with(TemporalAdjusters.lastDayOfMonth()));
    }
}
