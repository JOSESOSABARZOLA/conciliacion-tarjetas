package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.CruceFila;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.PartidaFila;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository.ValeFila;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La consulta de los cruces que una persona confirma o rechaza (SCR-009; HU-020; AP-264): cada uno con su vale, su
 * cuenta por cobrar y lo que no coincide entre los dos. Solo lee.
 */
@Service
public class CrucePropuestoQueryService {

    /** Los estados por los que se puede consultar. */
    public static final Set<String> ESTADOS = Set.of("PROPUESTO", "CONFIRMADO", "RECHAZADO");

    private static final String AUTORIZACION = "autorizacion";
    private static final String FECHA = "fecha";

    private final CrucePropuestoRepository cruces;

    public CrucePropuestoQueryService(CrucePropuestoRepository cruces) {
        this.cruces = cruces;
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
     * Un cruce propuesto, o que una persona ya resolvió.
     *
     * @param regla el nivel del pack con que se obtuvo
     * @param noCoinciden los datos del vale que no coinciden con los de la cuenta por cobrar
     * @param candidatasAlternas cuántas otras cuentas por cobrar se pueden elegir en su lugar
     */
    public record CrucePropuesto(
            long matchId,
            String estado,
            String regla,
            ValeDelCruce vale,
            CuentaPorCobrarDelCruce cuentaPorCobrar,
            List<String> noCoinciden,
            int candidatasAlternas) {}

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
        List<CrucePropuesto> contenido = cruces.pagina(corteId, estado, tamano, (long) pagina * tamano).stream()
                .map(CrucePropuestoQueryService::cruce)
                .toList();
        return new PaginaDeCruces(contenido, pagina, tamano, total, (int) Math.ceilDiv(total, (long) tamano));
    }

    @Transactional(readOnly = true)
    public Optional<CrucePropuesto> porId(long matchId) {
        return cruces.porId(matchId).map(CrucePropuestoQueryService::cruce);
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

    private static CrucePropuesto cruce(CruceFila fila) {
        ValeFila vale = fila.vale();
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
                noCoinciden(vale, fila.partida()),
                fila.candidatasAlternas());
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
