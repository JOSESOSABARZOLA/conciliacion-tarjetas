package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.persistencia.errores.CausaDeErrorRepository;
import com.veris.conciliacion.batch.persistencia.errores.CausaDeErrorRepository.RegistroFila;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.CausaDeRechazo;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.Clasificado;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.CuentaSinConciliar;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.ValeSinConciliar;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Por qué un vale quedó «Sin registro» (AP-405), con la misma regla del archivo de rechazados del banco (AP-401;
 * {@link ClasificadorDeRechazos}): se compara con las cuentas por cobrar libres de la última conciliación. Se calcula al
 * consultar y solo informa: no cambia el motivo guardado ni ningún resultado del cruce.
 */
@Service
public class CausaDeErrorQueryService {

    static final String SIN_REGISTRO = "SIN_REGISTRO";
    /** Cuántas cuentas por cobrar se comparan con el vale en el rastro, como las parecidas (D-T1). */
    static final int MAXIMO_DE_CUENTAS = 10;

    private static final String Y_REPROCESE = ", cargue el reporte nuevo y reprocese";

    private final CausaDeErrorRepository repositorio;

    public CausaDeErrorQueryService(CausaDeErrorRepository repositorio) {
        this.repositorio = repositorio;
    }

    /**
     * La causa de un error sin registro.
     *
     * @param explicacion cómo la lee la analista; vacía si en AX no hay nada parecido y basta con lo que dijo el cruce
     * @param cuentas los ids de las cuentas por cobrar que la explican, hasta {@value #MAXIMO_DE_CUENTAS}
     * @param parecido el importe del registro del ERP con el mismo lote y vale; solo si la causa es otro importe
     */
    public record CausaDelError(
            CausaDeRechazo causa, Optional<Explicacion> explicacion, List<Long> cuentas, Optional<Parecido> parecido) {}

    /**
     * Un importe parecido, que no es de una cuenta candidata: solo informa (AP-536).
     *
     * @param valor el del registro, o la suma si hay varios
     * @param diferencia el valor del vale menos ese
     */
    public record Parecido(Money valor, Money diferencia) {}

    public record Explicacion(String etiqueta, String quePaso, String queHacer) {}

    /** Si un error lleva causa: los que siguen en la bandeja sin registro. */
    static boolean aplica(String motivo, String estado) {
        return SIN_REGISTRO.equals(motivo) && ErrorConciliacionQueryService.tratable(estado);
    }

    /** La causa de cada vale pedido, por id del vale; vacía si el corte no se ha conciliado. */
    @Transactional(readOnly = true)
    public Map<Long, CausaDelError> causas(long corteId, Collection<Long> transaccionIds) {
        if (transaccionIds.isEmpty()) {
            return Map.of();
        }
        Optional<Long> carga = repositorio.cargaDeLaUltimaConciliacion(corteId);
        if (carga.isEmpty()) {
            return Map.of();
        }
        Set<Long> pedidos = Set.copyOf(transaccionIds);
        Map<Long, RegistroFila> vales = porId(repositorio.valesSinConciliar(corteId));
        List<String> lotes = vales.values().stream()
                .filter(vale -> pedidos.contains(vale.id()))
                .map(RegistroFila::lote)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, RegistroFila> cuentas = porId(repositorio.cuentasLibres(carga.get(), lotes));
        Map<Long, CausaDelError> causas = new HashMap<>();
        // Se clasifican con todos los del corte, para ver los vales repetidos del banco
        ClasificadorDeRechazos.clasificar(
                        vales.values().stream()
                                .sorted(Comparator.comparingLong(RegistroFila::id))
                                .map(CausaDeErrorQueryService::vale)
                                .toList(),
                        cuentas.values().stream()
                                .sorted(Comparator.comparingLong(RegistroFila::id))
                                .map(CausaDeErrorQueryService::cuenta)
                                .toList())
                .stream()
                .filter(clasificado -> pedidos.contains(clasificado.vale().id()))
                .forEach(clasificado -> causas.put(
                        clasificado.vale().id(),
                        causa(
                                clasificado,
                                vales.get(clasificado.vale().id()),
                                clasificado.relacionadas().stream()
                                        .map(relacionada -> cuentas.get(relacionada.id()))
                                        .toList())));
        return causas;
    }

    private static Map<Long, RegistroFila> porId(List<RegistroFila> filas) {
        return filas.stream().collect(Collectors.toMap(RegistroFila::id, Function.identity()));
    }

    private static ValeSinConciliar vale(RegistroFila fila) {
        return new ValeSinConciliar(
                fila.id(), fila.lote(), fila.voucher(), Money.exacto(fila.valor()), fila.fecha(), Optional.empty());
    }

    private static CuentaSinConciliar cuenta(RegistroFila fila) {
        return new CuentaSinConciliar(fila.id(), fila.lote(), fila.voucher(), Money.exacto(fila.valor()), fila.fecha());
    }

    static CausaDelError causa(Clasificado clasificado, RegistroFila vale, List<RegistroFila> cuentas) {
        // La que tiene los datos intercambiados explica el error mejor que otra del mismo valor
        Optional<RegistroFila> intercambiada = clasificado.causa() == CausaDeRechazo.VALE_DISTINTO
                ? cuentas.stream()
                        .filter(cuenta -> estanIntercambiados(vale, cuenta))
                        .findFirst()
                : Optional.empty();
        List<Long> ids = cuentas.stream()
                .sorted(Comparator.comparing(
                        cuenta -> !intercambiada.map(cuenta::equals).orElse(false)))
                .limit(MAXIMO_DE_CUENTAS)
                .map(RegistroFila::id)
                .toList();
        return new CausaDelError(
                clasificado.causa(),
                intercambiada
                        .map(cuenta -> intercambiados(vale, cuenta))
                        .or(() -> explicacion(clasificado, vale, cuentas)),
                ids,
                clasificado.causa() == CausaDeRechazo.VALOR_DISTINTO
                        ? Optional.of(new Parecido(
                                clasificado.valorRelacionado(),
                                clasificado.vale().valor().menos(clasificado.valorRelacionado())))
                        : Optional.empty());
    }

    /** AX tiene el número de vale donde va la autorización, y al revés. */
    private static boolean estanIntercambiados(RegistroFila vale, RegistroFila cuenta) {
        return vale.autorizacion() != null
                && vale.autorizacion().equals(cuenta.voucher())
                && vale.voucher().equals(cuenta.autorizacion());
    }

    private static Explicacion intercambiados(RegistroFila vale, RegistroFila cuenta) {
        return new Explicacion(
                etiqueta(CausaDeRechazo.VALE_DISTINTO),
                "El ERP tiene el vale y la autorización intercambiados en " + enElAsiento(cuenta) + ": vale "
                        + cuenta.voucher() + ", autorización " + cuenta.autorizacion()
                        + ". El lote, el valor y la fecha coinciden.",
                "En el ERP, en " + enElAsiento(cuenta) + ", ponga vale " + vale.voucher() + " y autorización "
                        + vale.autorizacion() + Y_REPROCESE);
    }

    /** Cómo se llama cada causa en la bandeja. */
    static String etiqueta(CausaDeRechazo causa) {
        return switch (causa) {
            case VALE_DISTINTO -> "Vale distinto en el ERP";
            case VALOR_DISTINTO -> "Valor distinto en el ERP";
            case SOLO_FECHA -> "Otra fecha en el ERP";
            case COBRO_DIVIDIDO -> "Cobro dividido en el ERP";
            case AMBIGUO -> "Registros repetidos";
            case SIN_REGISTRO_AX -> "Sin registro en el ERP";
            case RECHAZO_LIQUIDADOR, FORMULA_INCUMPLIDA ->
                throw new IllegalArgumentException("No es causa de un error sin registro: " + causa);
        };
    }

    private static Optional<Explicacion> explicacion(
            Clasificado clasificado, RegistroFila vale, List<RegistroFila> cuentas) {
        return switch (clasificado.causa()) {
            case VALE_DISTINTO ->
                Optional.of(new Explicacion(
                        etiqueta(clasificado.causa()),
                        "El ERP tiene el mismo lote, valor y fecha, pero con otro número de vale: "
                                + unidos(cuentas, RegistroFila::voucher) + " (" + asientos(cuentas) + ").",
                        "Compare los dos registros. Si son el mismo cobro, ponga en el ERP el vale " + vale.voucher()
                                + Y_REPROCESE + ". Si no, pida a caja el registro que falta"));
            case VALOR_DISTINTO ->
                Optional.of(new Explicacion(
                        etiqueta(clasificado.causa()),
                        "El ERP tiene el mismo lote y vale por " + clasificado.valorRelacionado()
                                + (cuentas.size() == 1 ? "" : " en " + cuentas.size() + " registros") + " ("
                                + asientos(cuentas) + "). El vale es de "
                                + clasificado.vale().valor() + ".",
                        "Compare el importe de los dos registros. Si el del ERP está mal, corríjalo allí"
                                + Y_REPROCESE));
            case SOLO_FECHA ->
                Optional.of(new Explicacion(
                        etiqueta(clasificado.causa()),
                        "El ERP tiene el mismo lote, vale y valor, pero "
                                + diferenciaDeFecha(
                                        vale.fecha(), cuentas.getFirst().fecha()) + " ("
                                + asientos(cuentas) + ").",
                        "Compare la fecha y la autorización de los dos registros. Si las del ERP están mal, corríjalas"
                                + " allí" + Y_REPROCESE));
            case COBRO_DIVIDIDO ->
                Optional.of(new Explicacion(
                        etiqueta(clasificado.causa()),
                        "El ERP tiene " + cuentas.size()
                                + " registros del mismo lote y vale que juntos suman el valor del" + " vale ("
                                + asientos(cuentas) + ").",
                        "Compare sus datos. Si son el mismo cobro, corrija en el ERP los que no coinciden"
                                + Y_REPROCESE));
            case AMBIGUO ->
                Optional.of(new Explicacion(
                        etiqueta(clasificado.causa()),
                        clasificado.igualesEnElBanco() > 1
                                ? "El banco envió " + clasificado.igualesEnElBanco()
                                        + " vales con el mismo lote, vale, valor y fecha. En el ERP hay "
                                        + cuentas.size()
                                        + (cuentas.size() == 1 ? " registro parecido." : " registros parecidos.")
                                : "El ERP tiene " + cuentas.size()
                                        + " registros con el mismo lote, vale, valor y fecha (" + asientos(cuentas)
                                        + ").",
                        "Revise cuál corresponde al vale. Si hay uno de más o falta uno en el ERP, corríjalo allí"
                                + Y_REPROCESE));
            case SIN_REGISTRO_AX ->
                clasificado.hayUnaIgual()
                        ? Optional.of(new Explicacion(
                                "Registro igual en el ERP, sin cruzar",
                                "El ERP tiene un registro con el mismo lote, vale, valor y fecha (" + asientos(cuentas)
                                        + "), pero no quedó cruzado con este vale.",
                                "Compare la autorización y mire en la historia del rastro si alguien rechazó el cruce."
                                        + " Si el dato del ERP está mal, corríjalo allí" + Y_REPROCESE))
                        : Optional.empty();
            case RECHAZO_LIQUIDADOR, FORMULA_INCUMPLIDA -> Optional.empty();
        };
    }

    private static String diferenciaDeFecha(LocalDate delVale, LocalDate deAx) {
        if (delVale == null || deAx == null) {
            return deAx == null ? "sin fecha" : "el vale no tiene fecha";
        }
        long dias = ChronoUnit.DAYS.between(delVale, deAx);
        return "con fecha de " + Math.abs(dias) + (Math.abs(dias) == 1 ? " día " : " días ")
                + (dias > 0 ? "después" : "antes");
    }

    private static String enElAsiento(RegistroFila cuenta) {
        return cuenta.asiento() == null ? "un registro sin asiento" : "el asiento " + cuenta.asiento();
    }

    private static String asientos(List<RegistroFila> cuentas) {
        String cuales = unidos(cuentas, RegistroFila::asiento);
        return cuales.isEmpty() ? "sin asiento" : (cuales.contains(",") ? "asientos " : "asiento ") + cuales;
    }

    /** Los valores distintos, separados por comas: hasta los que se muestran en el rastro. */
    private static String unidos(List<RegistroFila> cuentas, Function<RegistroFila, String> dato) {
        List<String> valores =
                cuentas.stream().map(dato).filter(Objects::nonNull).distinct().toList();
        return valores.stream().limit(MAXIMO_DE_CUENTAS).collect(Collectors.joining(", "))
                + (valores.size() > MAXIMO_DE_CUENTAS ? " y otros" : "");
    }
}
