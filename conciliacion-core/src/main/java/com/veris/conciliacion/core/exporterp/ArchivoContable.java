package com.veris.conciliacion.core.exporterp;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Valor;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Escribe y relee el archivo al ERP de una plantilla del pack (CMP-EXP; FLN-10). Sin campos vacíos, con los importes
 * exactos, con los decimales que pide el formato y sin separadores de miles, y en el orden fijo de la plantilla
 * (DIN-21). Una línea por registro y, si el formato lo pide, una cabecera con los nombres de las columnas (AP-260,
 * B-04). Una columna cuya fuente es la constante vacía ({@code ''}) va vacía a propósito, como las que el formato
 * heredado no usa; cualquier otra vacía impide generar el archivo. El contrato con Business Central sigue siendo
 * provisional (G-16; Q-116).
 */
public final class ArchivoContable {

    private static final Pattern CONSTANTE = Pattern.compile("'([^']*)'");
    private static final String FIN_DE_LINEA = "\n";
    private static final String FECHA_POR_OMISION = "AAAA-MM-DD";
    private static final String CONSTANTE_VACIA = "''";

    private ArchivoContable() {}

    /**
     * El archivo escrito.
     *
     * @param contenido el texto del archivo
     * @param lineas el contenido de cada línea, por nombre de columna, para guardarlo con su detalle
     * @param totalLineas cuántas líneas tiene
     * @param totalValor la suma del campo de valor de todas las líneas
     */
    public record Serializado(String contenido, List<Map<String, String>> lineas, int totalLineas, Money totalValor) {

        public Serializado {
            lineas = List.copyOf(lineas);
        }
    }

    /**
     * @param lineas los campos canónicos de cada línea
     * @param campoDeValor el campo canónico cuyo total se controla al releer
     * @throws ArchivoNoValido si una columna no tiene fuente, o un campo queda vacío o lleva el separador
     * @throws IllegalArgumentException si un importe tiene más de 2 decimales: nunca se redondea (RNF-040)
     */
    public static Serializado serializar(
            PlantillaContable plantilla, FormatoCsv formato, List<Map<String, Valor>> lineas, String campoDeValor) {
        List<String> problemas = new ArrayList<>();
        plantilla.columnas().stream()
                .filter(columna -> columna.fuente().isEmpty())
                .forEach(columna -> problemas.add("Columna " + columna.nombre() + ": sin fuente"));
        if (!problemas.isEmpty()) {
            throw new ArchivoNoValido(problemas);
        }
        StringBuilder contenido = new StringBuilder();
        if (formato.cabecera()) {
            plantilla.columnas().stream()
                    .filter(columna -> lleva(columna.nombre(), formato))
                    .forEach(
                            columna -> problemas.add("Cabecera, columna " + columna.nombre() + ": lleva el separador"));
            contenido.append(cabecera(plantilla, formato)).append(FIN_DE_LINEA);
        }
        List<Map<String, String>> escritas = new ArrayList<>();
        Money total = Money.CERO;
        for (int i = 0; i < lineas.size(); i++) {
            Map<String, Valor> campos = lineas.get(i);
            Map<String, String> linea = new LinkedHashMap<>();
            for (ColumnaContable columna : plantilla.columnas()) {
                String texto = texto(columna, campos, formato);
                if ((texto == null || texto.isBlank()) && !vaciaAProposito(columna)) {
                    problemas.add("Línea " + (i + 1) + ", columna " + columna.nombre() + ": vacía");
                } else if (texto != null && lleva(texto, formato)) {
                    problemas.add("Línea " + (i + 1) + ", columna " + columna.nombre() + ": lleva el separador");
                }
                linea.put(columna.nombre(), texto);
            }
            if (campos.get(campoDeValor) instanceof Valor.Numero numero) {
                total = total.mas(Money.exacto(numero.valor()));
            }
            escritas.add(linea);
            contenido.append(String.join(formato.delimitador(), linea.values())).append(FIN_DE_LINEA);
        }
        if (!problemas.isEmpty()) {
            throw new ArchivoNoValido(problemas);
        }
        return new Serializado(contenido.toString(), escritas, lineas.size(), total);
    }

    /**
     * Relee el archivo tal como quedó y comprueba que tiene las líneas y el total que se escribieron (VF-37), y la
     * cabecera de la plantilla si el formato la pide.
     *
     * @throws ArchivoNoValido si no coinciden, o una línea no tiene las columnas de la plantilla
     */
    public static void releer(
            String contenido,
            PlantillaContable plantilla,
            FormatoCsv formato,
            String campoDeValor,
            int lineasEsperadas,
            Money totalEsperado) {
        List<String> problemas = new ArrayList<>();
        int columnaDeValor = -1;
        for (int i = 0; i < plantilla.columnas().size(); i++) {
            if (plantilla
                    .columnas()
                    .get(i)
                    .fuente()
                    .filter(campoDeValor::equals)
                    .isPresent()) {
                columnaDeValor = i;
            }
        }
        List<String> lineas =
                contenido.lines().filter(linea -> !linea.isEmpty()).toList();
        if (formato.cabecera()) {
            if (lineas.isEmpty() || !lineas.getFirst().equals(cabecera(plantilla, formato))) {
                throw new ArchivoNoValido(List.of("La primera línea no es la cabecera de la plantilla"));
            }
            lineas = lineas.subList(1, lineas.size());
        }
        Money total = Money.CERO;
        for (int i = 0; i < lineas.size(); i++) {
            String[] columnas = lineas.get(i).split(Pattern.quote(formato.delimitador()), -1);
            if (columnas.length != plantilla.columnas().size()) {
                problemas.add("Línea " + (i + 1) + ": " + columnas.length + " columnas, y la plantilla tiene "
                        + plantilla.columnas().size());
            } else if (columnaDeValor >= 0) {
                try {
                    total = total.mas(Money.de(columnas[columnaDeValor].replace(formato.decimal(), ".")));
                } catch (IllegalArgumentException e) {
                    problemas.add("Línea " + (i + 1) + ": el valor no es un importe");
                }
            }
        }
        if (lineas.size() != lineasEsperadas) {
            problemas.add("El archivo releído tiene " + lineas.size() + " líneas y se escribieron " + lineasEsperadas);
        }
        if (problemas.isEmpty() && total.compareTo(totalEsperado) != 0) {
            problemas.add("El archivo releído suma " + total + " y se escribió " + totalEsperado);
        }
        if (!problemas.isEmpty()) {
            throw new ArchivoNoValido(problemas);
        }
    }

    private static String cabecera(PlantillaContable plantilla, FormatoCsv formato) {
        return String.join(
                formato.delimitador(),
                plantilla.columnas().stream().map(ColumnaContable::nombre).toList());
    }

    private static boolean lleva(String texto, FormatoCsv formato) {
        return texto.contains(formato.delimitador()) || texto.contains("\n") || texto.contains("\r");
    }

    private static boolean vaciaAProposito(ColumnaContable columna) {
        return columna.fuente().filter(CONSTANTE_VACIA::equals).isPresent();
    }

    private static String texto(ColumnaContable columna, Map<String, Valor> campos, FormatoCsv formato) {
        String fuente = columna.fuente().orElseThrow();
        Matcher constante = CONSTANTE.matcher(fuente);
        if (constante.matches()) {
            return constante.group(1);
        }
        return switch (campos.getOrDefault(fuente, Valor.Nulo.VALOR)) {
            case Valor.Texto texto -> texto.valor();
            case Valor.Numero numero -> importe(numero.valor(), formato);
            case Valor.Fecha fecha ->
                fecha.valor().format(formateador(columna.formato().orElse(FECHA_POR_OMISION)));
            default -> null;
        };
    }

    private static String importe(BigDecimal valor, FormatoCsv formato) {
        String texto = Money.exacto(valor).toString();
        if (formato.decimalesMinimos() < Money.ESCALA && texto.endsWith("0")) {
            texto = texto.substring(0, texto.length() - 1);
        }
        return texto.replace(".", formato.decimal());
    }

    private static DateTimeFormatter formateador(String formato) {
        return DateTimeFormatter.ofPattern(formato.replace("AAAA", "uuuu").replace("DD", "dd"))
                .withResolverStyle(ResolverStyle.STRICT);
    }
}
