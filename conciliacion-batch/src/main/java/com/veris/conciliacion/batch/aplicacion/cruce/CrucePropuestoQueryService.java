package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.CruceFila;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.OtraFila;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.PartidaFila;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.ValeFila;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La consulta de los cruces que una persona confirma o rechaza (SCR-009; HU-020; AP-264): cada uno con su vale, su
 * cuenta por cobrar y lo que no coincide entre los dos. Solo lee.
 */
@Service
public class CrucePropuestoQueryService {

    /**
     * Los estados por los que se puede consultar. {@code OBSERVADO} no es un estado del cruce: son los que el motor
     * concilió solo aunque la autorización no coincide (AP-542).
     */
    public static final Set<String> ESTADOS =
            Set.of("PROPUESTO", "CONFIRMADO", "RECHAZADO", CrucePropuestoRepository.OBSERVADO);

    private static final String AUTORIZACION = "autorizacion";
    private static final String FECHA = "fecha";
    private static final String DEBIL = "DEBIL";

    /** Cuántas otras cuentas por cobrar del lote y el voucher se dan por cruce (AP-312). */
    static final int MAXIMO_DE_OTRAS = 10;

    private final CrucePropuestoRepository cruces;
    private final BankPackQueryService packs;

    public CrucePropuestoQueryService(CrucePropuestoRepository cruces, BankPackQueryService packs) {
        this.cruces = cruces;
        this.packs = packs;
    }

    /** El vale, como llegó en el archivo del liquidador. */
    public record ValeDelCruce(
            long id,
            long corteId,
            Optional<Long> liquidacionId,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            Money valor) {}

    /** La cuenta por cobrar, con sus llaves como están en el ERP. */
    public record CuentaPorCobrarDelCruce(
            long id,
            String identidadHash,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            Money valor,
            String asiento,
            String perfil) {}

    /**
     * Otra cuenta por cobrar con el lote y el voucher del vale (AP-312).
     *
     * @param noCoinciden los datos del vale que no coinciden con los de esta cuenta por cobrar, comparados normalizados
     *     como en el rastro de un error
     * @param cruzadaConOtroVale si tiene un cruce vivo, propuesto o confirmado, con otro vale
     */
    public record OtraCuentaPorCobrar(
            CuentaPorCobrarDelCruce cuentaPorCobrar, List<String> noCoinciden, boolean cruzadaConOtroVale) {}

    /**
     * Un cruce propuesto, o que una persona ya resolvió.
     *
     * @param regla el nivel del pack con que se obtuvo
     * @param noCoinciden los datos del vale que no coinciden con los de la cuenta por cobrar
     * @param candidatasAlternas cuántas otras cuentas por cobrar se pueden elegir en su lugar
     * @param porImporte si se propone por ser la única con el importe del vale en una regla que concilia sola (AP-266)
     * @param otrasDelLoteYVoucher las otras cuentas por cobrar del reporte con el lote y el voucher del vale (AP-312)
     * @param observacion por qué se mira un cruce que el motor concilió solo ({@link ObservacionDelCruce})
     */
    public record CrucePropuesto(
            long matchId,
            String estado,
            String regla,
            ValeDelCruce vale,
            CuentaPorCobrarDelCruce cuentaPorCobrar,
            List<String> noCoinciden,
            int candidatasAlternas,
            boolean porImporte,
            List<OtraCuentaPorCobrar> otrasDelLoteYVoucher,
            Optional<String> observacion) {}

    /**
     * Una cuenta por cobrar que se puede cruzar con el vale de un cruce.
     *
     * @param propuesta si es la que propuso el motor
     */
    public record Candidata(CuentaPorCobrarDelCruce cuentaPorCobrar, boolean propuesta, List<String> noCoinciden) {}

    public record PaginaDeCruces(
            List<CrucePropuesto> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    /** Los cruces de un corte en un estado, en orden de id. */
    @Transactional(readOnly = true)
    public PaginaDeCruces delCorte(long corteId, String estado, int pagina, int tamano) {
        long total = cruces.contar(corteId, estado);
        List<CrucePropuesto> contenido = conSusOtras(cruces.pagina(corteId, estado, tamano, (long) pagina * tamano));
        return new PaginaDeCruces(contenido, pagina, tamano, total, (int) Math.ceilDiv(total, (long) tamano));
    }

    @Transactional(readOnly = true)
    public Optional<CrucePropuesto> porId(long matchId) {
        return cruces.porId(matchId).map(fila -> conSusOtras(List.of(fila)).getFirst());
    }

    /**
     * La cuenta por cobrar del cruce y las que se pueden elegir en su lugar: las de la carga sellada en su corrida con el
     * lote, el voucher y el valor del vale, que no están cruzadas con otro vale (CA-020-03).
     *
     * @return vacío si el cruce no existe
     */
    @Transactional(readOnly = true)
    public Optional<List<Candidata>> candidatas(long matchId) {
        return cruces.porId(matchId)
                .map(cruce -> cruces.candidatas(matchId).stream()
                        .map(partida -> new Candidata(
                                cuentaPorCobrar(partida),
                                partida.id() == cruce.partida().id(),
                                noCoinciden(cruce.vale(), partida)))
                        .toList());
    }

    /** Los cruces con las otras cuentas por cobrar de su lote y su voucher, en una sola consulta. */
    private List<CrucePropuesto> conSusOtras(List<CruceFila> filas) {
        Map<Long, List<OtraFila>> otras =
                cruces.otrasDelLoteYVoucher(filas.stream().map(CruceFila::id).toList(), MAXIMO_DE_OTRAS).stream()
                        .collect(Collectors.groupingBy(OtraFila::matchId));
        return filas.stream()
                .map(fila -> cruce(fila, otras.getOrDefault(fila.id(), List.of())))
                .toList();
    }

    /**
     * Si el cruce se propuso por ser la única candidata con el importe del vale: se guardó como débil con una regla que
     * no lo es (CruceService). Si la regla mira la fecha y no es la misma, pudo proponerse por eso (AP-402): entonces es
     * por el importe solo si hay otra cuenta por cobrar libre con las llaves de la regla. Una regla que ya exige el
     * importe nunca propone por él (AP-542). Si el pack con que se cruzó ya
     * no está desplegado, no se sabe y se dice que no.
     */
    private boolean porImporte(CruceFila fila, List<OtraCuentaPorCobrar> otras) {
        return DEBIL.equals(fila.tipo())
                && packs.porId(fila.bankPackId()).stream()
                        .flatMap(desplegado -> desplegado.pack().nivelesDeCruce().stream())
                        .filter(nivel -> nivel.id().equals(fila.regla()))
                        .anyMatch(nivel -> !nivel.debil()
                                && !nivel.llaves().contains(NivelDeCruce.VALOR_DEL_VALE)
                                && (!fueraDelMargen(fila, nivel)
                                        || otras.stream().anyMatch(otra -> esOtraCandidata(otra, nivel))));
    }

    private static boolean fueraDelMargen(CruceFila fila, NivelDeCruce nivel) {
        if (nivel.margenDeFecha().isEmpty()) {
            return false;
        }
        LocalDate deLaPartida = fila.partida().fecha();
        return deLaPartida == null
                || Math.abs(ChronoUnit.DAYS.between(fila.vale().fecha(), deLaPartida))
                        > nivel.margenDeFecha().getAsInt();
    }

    private static boolean esOtraCandidata(OtraCuentaPorCobrar otra, NivelDeCruce nivel) {
        return !otra.cruzadaConOtroVale()
                && DatosDelCruce.datosDeLasLlaves(nivel.llaves()).stream().noneMatch(otra.noCoinciden()::contains);
    }

    private CrucePropuesto cruce(CruceFila fila, List<OtraFila> otras) {
        ValeFila vale = fila.vale();
        List<OtraCuentaPorCobrar> lasOtras =
                otras.stream().map(otra -> otra(vale, otra)).toList();
        List<String> noCoinciden = noCoinciden(vale, fila.partida());
        return new CrucePropuesto(
                fila.id(),
                fila.estado(),
                fila.regla(),
                new ValeDelCruce(
                        vale.id(),
                        vale.corteId(),
                        Optional.ofNullable(vale.liquidacionId()),
                        vale.numeroLiquidacion(),
                        vale.lote(),
                        vale.voucher(),
                        vale.autorizacion(),
                        vale.fecha(),
                        Money.exacto(vale.valor())),
                cuentaPorCobrar(fila.partida()),
                noCoinciden,
                fila.candidatasAlternas(),
                porImporte(fila, lasOtras),
                lasOtras,
                ObservacionDelCruce.de(
                        fila.tipo(),
                        fila.estado(),
                        noCoinciden,
                        vale.autorizacion(),
                        fila.partida().autorizacion()));
    }

    private static OtraCuentaPorCobrar otra(ValeFila vale, OtraFila otra) {
        PartidaFila partida = otra.partida();
        List<String> noCoinciden = new DatosDelCruce(
                        vale.lote(), vale.voucher(), vale.autorizacion(), vale.fecha(), vale.valor())
                .noCoincidenCon(new DatosDelCruce(
                        otra.lote(),
                        otra.voucher(),
                        partida.autorizacionNormalizada(),
                        partida.fecha(),
                        partida.valor()));
        return new OtraCuentaPorCobrar(cuentaPorCobrar(partida), noCoinciden, otra.cruzadaConOtroVale());
    }

    private static CuentaPorCobrarDelCruce cuentaPorCobrar(PartidaFila partida) {
        return new CuentaPorCobrarDelCruce(
                partida.id(),
                partida.identidadHash(),
                partida.lote(),
                partida.voucher(),
                partida.autorizacion(),
                partida.fecha(),
                Money.exacto(partida.valor()),
                partida.asiento(),
                partida.perfil());
    }

    /** El lote, el voucher y el valor coinciden siempre: son los que definen una candidata. */
    private static List<String> noCoinciden(ValeFila vale, PartidaFila partida) {
        List<String> distintos = new ArrayList<>();
        if (!Objects.equals(vale.autorizacion(), partida.autorizacionNormalizada())) {
            distintos.add(AUTORIZACION);
        }
        if (!Objects.equals(vale.fecha(), partida.fecha())) {
            distintos.add(FECHA);
        }
        return List.copyOf(distintos);
    }
}
