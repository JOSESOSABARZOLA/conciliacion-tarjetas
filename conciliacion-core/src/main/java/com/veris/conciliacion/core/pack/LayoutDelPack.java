package com.veris.conciliacion.core.pack;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Un layout de un pack, ya validado, en tipos: lo que la ingesta y el parser declarativo necesitan de él.
 *
 * @param ruta archivo del layout dentro del pack, como {@code layouts/sftp-liquidacion.yaml}
 * @param id identificador del layout
 * @param rol qué insumo describe
 * @param patronNombre patrón de nombre con comodines {@code *} y {@code ?}; vacío si el pack no lo da o está
 *     {@code POR_CONFIRMAR}
 * @param campos las columnas del archivo, en el orden del layout
 * @param archivo cómo es el archivo: formato, hoja, filas y marca por archivo
 * @param filtros las exclusiones, en su orden
 * @param derivados los campos que se calculan con una expresión
 * @param cuadre los bloques de cabecera, detalle y total, si el archivo los tiene
 */
public record LayoutDelPack(
        String ruta,
        String id,
        RolLayout rol,
        Optional<String> patronNombre,
        List<CampoDelLayout> campos,
        ArchivoDelLayout archivo,
        List<FiltroDeExclusion> filtros,
        List<Derivado> derivados,
        Optional<CuadrePorBloque> cuadre) {

    private static final String POR_CONFIRMAR = "POR_CONFIRMAR";

    /**
     * Una columna del archivo.
     *
     * @param origen nombre de la columna en el archivo; {@code POR_CONFIRMAR} si la fuente no lo da
     * @param destino campo canónico, o {@code ignorar}
     * @param tipo tipo del campo en el layout ({@code string}, {@code decimal}, {@code fecha}…)
     * @param formatoOrigen el formato de una fecha en el archivo, como {@code AAAAMMDD}, si el layout lo da
     * @param obligatorio si un registro sin este valor queda observado
     * @param datoPersonal si la columna trae datos personales y no se guarda en el registro original
     * @param transformaciones las del layout, en su orden
     */
    public record CampoDelLayout(
            String origen,
            String destino,
            String tipo,
            Optional<String> formatoOrigen,
            boolean obligatorio,
            boolean datoPersonal,
            List<Transformacion> transformaciones) {

        public CampoDelLayout {
            transformaciones = List.copyOf(transformaciones);
        }

        /** Una columna sin obligatoriedad, sin dato personal y sin transformaciones. */
        public CampoDelLayout(String origen, String destino, String tipo) {
            this(origen, destino, tipo, Optional.empty(), false, false, List.of());
        }

        /** Si la fuente da el nombre de la columna. */
        public boolean origenConocido() {
            return !POR_CONFIRMAR.equals(origen);
        }
    }

    /** Una transformación de una columna, con sus parámetros en texto. */
    public record Transformacion(String tipo, Map<String, String> parametros) {

        public Transformacion {
            parametros = Map.copyOf(parametros);
        }
    }

    /**
     * Cómo es el archivo.
     *
     * @param formato el del layout, como {@code xls}
     * @param hojaIndice la hoja por su posición, desde 0; vacía si el layout no la da
     * @param filaInicioDatos la primera fila de datos, desde 1
     * @param tieneCabecera si la fila anterior a los datos trae los nombres de las columnas
     * @param marcaPorArchivo la marca de todos los registros según el nombre del archivo (AP-188 a)
     */
    public record ArchivoDelLayout(
            String formato,
            Optional<Integer> hojaIndice,
            int filaInicioDatos,
            boolean tieneCabecera,
            List<MarcaPorArchivo> marcaPorArchivo) {

        public ArchivoDelLayout {
            marcaPorArchivo = List.copyOf(marcaPorArchivo);
        }

        /** La marca que fija el nombre del archivo, si alguna regla lo admite. */
        public Optional<String> marcaDe(String nombreArchivo) {
            return marcaPorArchivo.stream()
                    .filter(regla -> comoExpresionRegular(regla.patronNombre())
                            .matcher(nombreArchivo)
                            .matches())
                    .map(MarcaPorArchivo::marca)
                    .findFirst();
        }
    }

    /** Una regla de marca por archivo. */
    public record MarcaPorArchivo(String patronNombre, String marca) {}

    /** Una exclusión: los registros que cumplen la condición no son vouchers. */
    public record FiltroDeExclusion(String id, String condicion, String motivo, boolean afectaTotales) {}

    /** Un campo calculado con una expresión del evaluador. */
    public record Derivado(String destino, String expresion) {}

    /**
     * Los bloques del archivo (AP-188 b): cada uno empieza con un registro de inicio, sigue con el detalle y termina con
     * un total, que trae la suma del detalle en los campos de {@code importes}.
     */
    public record CuadrePorBloque(
            String campoTipo, String tipoInicio, String tipoDetalle, String tipoTotal, List<String> importes) {

        public CuadrePorBloque {
            importes = List.copyOf(importes);
        }
    }

    public LayoutDelPack {
        Objects.requireNonNull(ruta, "ruta");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rol, "rol");
        Objects.requireNonNull(archivo, "archivo");
        patronNombre = patronNombre.filter(LayoutDelPack::confirmado);
        campos = List.copyOf(campos);
        filtros = List.copyOf(filtros);
        derivados = List.copyOf(derivados);
    }

    /**
     * Si un nombre de archivo cumple el patrón, sin distinguir mayúsculas. Sin patrón, ningún nombre lo cumple: el
     * nombre es solo un dato y nunca se adivina el layout.
     */
    public boolean admiteNombre(String nombre) {
        return patronNombre
                .map(LayoutDelPack::comoExpresionRegular)
                .map(patron -> patron.matcher(nombre).matches())
                .orElse(false);
    }

    static boolean confirmado(String valor) {
        return !valor.isBlank() && !POR_CONFIRMAR.equals(valor);
    }

    private static Pattern comoExpresionRegular(String patron) {
        StringBuilder regex = new StringBuilder();
        patron.codePoints().forEach(c -> {
            switch (c) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(Pattern.quote(Character.toString(c)));
            }
        });
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
