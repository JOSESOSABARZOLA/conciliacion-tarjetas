package com.veris.conciliacion.batch.aplicacion.cruce;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Los datos con que se comparan un vale y una cuenta por cobrar, ya normalizados. Lo que no coincide se cuenta igual en
 * el rastro de un error (AP-276) y en el detalle del voucher (AP-306).
 */
public record DatosDelCruce(String lote, String voucher, String autorizacion, LocalDate fecha, BigDecimal valor) {

    public static final String LOTE = "lote";
    public static final String VOUCHER = "voucher";
    public static final String AUTORIZACION = "autorizacion";
    public static final String FECHA = "fecha";
    public static final String VALOR = "valor";

    /**
     * Con qué dato se compara cada llave del cruce que no se llama igual: el total del vale, con el importe de la cuenta
     * por cobrar, y la fecha del vale, con su fecha de registro (PartidaAbiertaErpRepository.LLAVES).
     */
    private static final Map<String, String> DATO_DE_LA_LLAVE = Map.of("valor_total", VALOR, "fecha_vale", FECHA);

    /** Los datos de este vale que no coinciden con los de la cuenta por cobrar, en el orden de este registro. */
    public List<String> noCoincidenCon(DatosDelCruce cuentaPorCobrar) {
        List<String> distintos = new ArrayList<>();
        if (!Objects.equals(lote, cuentaPorCobrar.lote())) {
            distintos.add(LOTE);
        }
        if (!Objects.equals(voucher, cuentaPorCobrar.voucher())) {
            distintos.add(VOUCHER);
        }
        if (!Objects.equals(autorizacion, cuentaPorCobrar.autorizacion())) {
            distintos.add(AUTORIZACION);
        }
        if (!Objects.equals(fecha, cuentaPorCobrar.fecha())) {
            distintos.add(FECHA);
        }
        if (valor.compareTo(cuentaPorCobrar.valor()) != 0) {
            distintos.add(VALOR);
        }
        return List.copyOf(distintos);
    }

    /** Las llaves de un nivel del pack con el nombre de su dato; una llave sin dato aquí conserva su nombre. */
    public static List<String> datosDeLasLlaves(List<String> llaves) {
        return llaves.stream()
                .map(llave -> DATO_DE_LA_LLAVE.getOrDefault(llave, llave))
                .toList();
    }
}
