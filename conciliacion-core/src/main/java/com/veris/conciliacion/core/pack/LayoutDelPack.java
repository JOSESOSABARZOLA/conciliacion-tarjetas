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
 * @param deshabilitados los archivos de la entrega que no se procesan, con su motivo (AP-253)
 * @param campos las columnas del archivo, en el orden del layout
 * @param archivo cómo es el archivo: formato, hoja, filas y marca por archivo
 * @param filtros las exclusiones, en su orden
 * @param derivados los campos que se calculan con una expresión; los que están {@code POR_CONFIRMAR} no se calculan
 * @param cuadre los bloques de cabecera, detalle y total, si el archivo los tiene
 */
public record LayoutDelPack(
        String ruta,
        String id,
        RolLayout rol,
        Optional<String> patronNombre,
        List<ArchivoDeshabilitado> deshabilitados,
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
     * @param origenProvisional con qué nombre se lee un origen {@code POR_CONFIRMAR} en un pack en borrador (AP-188,
     *     decisión 2); V6 no lo admite junto a un origen conocido ni en producción
     * @param destino campo canónico, o {@code ignorar}
     * @param tipo tipo del campo en el layout ({@code string}, {@code decimal}, {@code fecha}…)
     * @param formatoOrigen el formato de una fecha en el archivo, como {@code AAAAMMDD}, si el layout lo da
     * @param obligatorio si un registro sin este valor queda observado
     * @param datoPersonal si la columna trae datos personales y no se guarda en el registro original
     * @param opcional si el archivo puede no traer la columna; solo una columna con destino {@code ignorar} (AP-412)
     * @param transformaciones las del layout, en su orden
     */
    public record CampoDelLayout(
            String origen,
            Optional<String> origenProvisional,
            String destino,
            String tipo,
            Optional<String> formatoOrigen,
            boolean obligatorio,
            boolean datoPersonal,
            boolean opcional,
            List<Transformacion> transformaciones) {

        public CampoDelLayout {
            transformaciones = List.copyOf(transformaciones);
        }

        /** Una columna sin nombre provisional, sin obligatoriedad, sin dato personal, no opcional y sin transformaciones. */
        public CampoDelLayout(String origen, String destino, String tipo) {
            this(origen, Optional.empty(), destino, tipo, Optional.empty(), false, false, false, List.of());
        }

        /** Si la fuente da el nombre de la columna. */
        public boolean origenConocido() {
            return !POR_CONFIRMAR.equals(origen);
        }

        /** El nombre con el que se lee la columna: el de la fuente o, si está por confirmar, el provisional. */
        public Optional<String> columna() {
            return origenConocido() ? Optional.of(origen) : origenProvisional;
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
     * @param formato el del layout, como {@code xls}; {@code POR_CONFIRMAR} si la fuente no lo da
     * @param formatoProvisional con qué formato se lee un formato {@code POR_CONFIRMAR} en un pack en borrador (AP-188,
     *     decisión 2)
     * @param hojaIndice la hoja por su posición, desde 0; vacía si el layout no la da
     * @param filaInicioDatos la primera fila de datos, desde 1
     * @param tieneCabecera si la fila anterior a los datos trae los nombres de las columnas
     * @param marcaPorArchivo la marca de todos los registros según el nombre del archivo (AP-188 a)
     */
    public record ArchivoDelLayout(
            String formato,
            Optional<String> formatoProvisional,
            Optional<Integer> hojaIndice,
            int filaInicioDatos,
            boolean tieneCabecera,
            List<MarcaPorArchivo> marcaPorArchivo) {

        public ArchivoDelLayout {
            marcaPorArchivo = List.copyOf(marcaPorArchivo);
        }

        /** El formato con el que se lee el archivo: el de la fuente o, si está por confirmar, el provisional. */
        public Optional<String> formatoDeLectura() {
            return confirmado(formato) ? Optional.of(formato) : formatoProvisional;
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

    /** Un archivo de la entrega que no se procesa, por su nombre, y por qué. */
    public record ArchivoDeshabilitado(String patronNombre, String motivo) {}

    /** Una exclusión: los registros que cumplen la condición no son vouchers. */
    public record FiltroDeExclusion(String id, String condicion, String motivo, boolean afectaTotales) {}

    /** Un campo calculado con una expresión del evaluador. */
    public record Derivado(String destino, String expresion) {}

    /**
     * Los bloques del archivo (AP-188 b): cada uno empieza con un registro de inicio, sigue con el detalle y termina con
     * un total, que trae la suma del detalle en los campos de {@code importes}.
     *
     * @param tiposDetalle los tipos de registro que son un vale (AP-409: en Diners, 2 y 5)
     * @param sinRechazados si el total del bloque no suma los vales que rechazó el liquidador, según la condición de
     *     rechazo del pack (AP-409)
     * @param campoFechaPago el campo cuya columna, en el registro de inicio, trae la fecha de pago del bloque; vacío si
     *     el archivo no la trae (AP-285)
     */
    public record CuadrePorBloque(
            String campoTipo,
            String tipoInicio,
            List<String> tiposDetalle,
            String tipoTotal,
            List<String> importes,
            boolean sinRechazados,
            Optional<String> campoFechaPago) {

        public CuadrePorBloque {
            tiposDetalle = List.copyOf(tiposDetalle);
            importes = List.copyOf(importes);
            Objects.requireNonNull(campoFechaPago, "campoFechaPago");
        }
    }

    public LayoutDelPack {
        Objects.requireNonNull(ruta, "ruta");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rol, "rol");
        Objects.requireNonNull(archivo, "archivo");
        patronNombre = patronNombre.filter(LayoutDelPack::confirmado);
        deshabilitados = List.copyOf(deshabilitados);
        campos = List.copyOf(campos);
        filtros = List.copyOf(filtros);
        derivados = derivados.stream()
                .filter(derivado -> confirmado(derivado.expresion()))
                .toList();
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

    /** Por qué no se procesa un archivo con este nombre, sin distinguir mayúsculas; vacío si se procesa. */
    public Optional<String> motivoDeshabilitado(String nombre) {
        return deshabilitados.stream()
                .filter(regla -> comoExpresionRegular(regla.patronNombre())
                        .matcher(nombre)
                        .matches())
                .map(ArchivoDeshabilitado::motivo)
                .findFirst();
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
