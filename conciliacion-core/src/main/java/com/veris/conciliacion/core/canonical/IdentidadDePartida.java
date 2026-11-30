package com.veris.conciliacion.core.canonical;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * La identidad de negocio de una cuenta por cobrar del reporte de BC, que no cambia entre cargas mientras siga abierta
 * (DEC-006 p. 1). Es el único lugar donde vive la regla; la base de datos solo comprueba el formato
 * (DATA_MODEL_CHANGE_PROPOSAL §2.2).
 *
 * <p>Regla {@value #REGLA}, provisional hasta Q-68 (DEC-006 §3): la huella SHA-256, en hexadecimal, de lote, voucher,
 * autorización, asiento y valor, ya normalizados y unidos con {@code |}, con el valor a dos decimales y los vacíos como
 * texto vacío.
 */
public final class IdentidadDePartida {

    /** Con qué regla se calcula la huella ({@code identidad_regla}). */
    public static final String REGLA = "PROVISIONAL-1";

    private static final String SEPARADOR = "|";

    private IdentidadDePartida() {}

    /** La huella de una cuenta por cobrar; un campo nulo cuenta como texto vacío. */
    public static String huella(String lote, String voucher, String autorizacion, String asiento, Money valor) {
        String texto = Stream.of(lote, voucher, autorizacion, asiento, valor.toString())
                .map(campo -> campo == null ? "" : campo)
                .collect(Collectors.joining(SEPARADOR));
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }

    /**
     * Las huellas que aparecen más de una vez en una carga: ninguna de esas filas entra en el cruce (DEC-006 p. 2;
     * DATA_MODEL_CHANGE_PROPOSAL §2.2, punto 2).
     */
    public static Set<String> repetidas(List<String> huellas) {
        Set<String> vistas = new HashSet<>();
        return huellas.stream().filter(huella -> !vistas.add(huella)).collect(Collectors.toSet());
    }
}
