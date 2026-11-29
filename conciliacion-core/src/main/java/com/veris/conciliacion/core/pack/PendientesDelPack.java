package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.canonical.CamposCanonicos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Lo que queda pendiente en un pack (AP-186).
 *
 * <ul>
 *   <li><b>V6:</b> cada {@code POR_CONFIRMAR}. En un campo crítico (llaves, fórmulas, cuentas, y el canal del
 *       archivo para BC) deshabilita el pack en producción; en borrador, y fuera de los campos críticos, es un
 *       aviso del lint (DOC-013 §3.1.1, §3.1.5 y §3.1.7).
 *   <li><b>V10:</b> cada expresión. El evaluador que la compila llega con TSK-014 (pieza 4): hasta entonces es un
 *       aviso en borrador y un error en producción.
 * </ul>
 */
final class PendientesDelPack {

    private static final Map<TipoArchivo, List<Pattern>> CRITICOS = Map.of(
            TipoArchivo.MATCHING,
                    List.of(Pattern.compile("/matching/niveles/\\d+/(llaves/\\d+|transformacion_llave/.+)")),
            TipoArchivo.CALCULOS, List.of(Pattern.compile("/calculos/formulas/\\d+/expresion")),
            TipoArchivo.CONTABILIZACION,
                    List.of(
                            Pattern.compile("/contabilizacion/cuentas/[^/]+"),
                            Pattern.compile("/contabilizacion/destino/canal")));

    private static final Map<TipoArchivo, List<Pattern>> EXPRESIONES = Map.of(
            TipoArchivo.BANK, List.of(Pattern.compile("/alertas/\\d+/condicion")),
            TipoArchivo.LAYOUT,
                    List.of(
                            Pattern.compile("/filtros_exclusion/\\d+/condicion"),
                            Pattern.compile("/derivados/\\d+/expresion"),
                            Pattern.compile("/validaciones/\\d+/regla")),
            TipoArchivo.MATCHING,
                    List.of(
                            Pattern.compile("/matching/niveles/\\d+/transformacion_llave/.+"),
                            Pattern.compile("/matching/pendientes_legitimos/\\d+/condicion")),
            TipoArchivo.CALCULOS, List.of(Pattern.compile("/calculos/formulas/\\d+/expresion")));

    private static final Pattern ORIGEN = Pattern.compile("/campos/(\\d+)/origen");
    private static final Pattern FUENTE_PLANTILLA =
            Pattern.compile("/contabilizacion/plantillas/\\d+/columnas/\\d+/fuente");

    private PendientesDelPack() {}

    /**
     * Revisa todos los archivos del pack. En un liquidador revisa además los layouts del pack común: el origen de una
     * llave de cruce por confirmar en la contraparte es un campo crítico de este pack.
     */
    static void revisar(PackLeido pack, PackLeido comun, CamposCanonicos campos, ModoPack modo, Hallazgos hallazgos) {
        Set<String> llaves =
                pack.contenido().ambito() == AmbitoPack.LIQUIDADOR ? ReglasDelPack.llavesDeCruce(pack) : Set.of();
        for (Map.Entry<String, JsonNode> archivo : pack.arboles().entrySet()) {
            TipoArchivo tipo = pack.tipos().get(archivo.getKey());
            Recorrido.textos(archivo.getValue(), (ruta, valor) -> {
                if (ReglasDelPack.POR_CONFIRMAR.equals(valor)) {
                    boolean critico = esCritico(tipo, ruta, archivo.getValue(), llaves);
                    porConfirmar(archivo.getKey(), ruta, critico, modo, hallazgos);
                } else if (esExpresion(tipo, ruta, valor, campos)) {
                    expresion(archivo.getKey(), ruta, modo, hallazgos);
                }
            });
        }
        if (comun != null) {
            llavesPorConfirmarEnElComun(comun, llaves, modo, hallazgos);
        }
    }

    private static boolean esCritico(TipoArchivo tipo, String ruta, JsonNode arbol, Set<String> llaves) {
        if (tipo == TipoArchivo.LAYOUT) {
            Matcher origen = ORIGEN.matcher(ruta);
            return origen.matches()
                    && llaves.contains(Recorrido.texto(arbol.path("campos")
                            .path(Integer.parseInt(origen.group(1)))
                            .path("destino")));
        }
        return CRITICOS.getOrDefault(tipo, List.of()).stream()
                .anyMatch(patron -> patron.matcher(ruta).matches());
    }

    private static boolean esExpresion(TipoArchivo tipo, String ruta, String valor, CamposCanonicos campos) {
        if (tipo == TipoArchivo.CONTABILIZACION
                && FUENTE_PLANTILLA.matcher(ruta).matches()) {
            return ReglasDelPack.claseDeFuente(valor, campos) == ReglasDelPack.ClaseFuente.EXPRESION;
        }
        return EXPRESIONES.getOrDefault(tipo, List.of()).stream()
                .anyMatch(patron -> patron.matcher(ruta).matches());
    }

    private static void porConfirmar(String archivo, String ruta, boolean critico, ModoPack modo, Hallazgos hallazgos) {
        if (critico && modo == ModoPack.PRODUCCION) {
            hallazgos.error(
                    "V6", archivo, ruta, "POR_CONFIRMAR en un campo crítico: el pack no puede estar en producción");
        } else {
            hallazgos.aviso(
                    "V6",
                    archivo,
                    ruta,
                    critico ? "POR_CONFIRMAR en un campo crítico: impide pasar el pack a producción" : "POR_CONFIRMAR");
        }
    }

    private static void expresion(String archivo, String ruta, ModoPack modo, Hallazgos hallazgos) {
        if (modo == ModoPack.PRODUCCION) {
            hallazgos.error(
                    "V10",
                    archivo,
                    ruta,
                    "Expresión sin compilar: el evaluador llega con TSK-014 y, sin él, el pack no puede estar en"
                            + " producción");
        } else {
            hallazgos.aviso("V10", archivo, ruta, "Expresión pendiente de compilar con el evaluador (TSK-014)");
        }
    }

    private static void llavesPorConfirmarEnElComun(
            PackLeido comun, Set<String> llaves, ModoPack modo, Hallazgos hallazgos) {
        for (Map.Entry<String, JsonNode> layout : comun.de(TipoArchivo.LAYOUT)) {
            JsonNode columnas = layout.getValue().path("campos");
            for (int i = 0; i < columnas.size(); i++) {
                JsonNode columna = columnas.get(i);
                if (llaves.contains(Recorrido.texto(columna.path("destino")))
                        && ReglasDelPack.POR_CONFIRMAR.equals(Recorrido.texto(columna.path("origen")))) {
                    String archivo = PackLeido.prefijo(comun.contenido()) + layout.getKey();
                    String ruta = "/campos/" + i + "/origen";
                    String llave = Recorrido.texto(columna.path("destino"));
                    if (modo == ModoPack.PRODUCCION) {
                        hallazgos.errorEn(
                                archivo,
                                "V6",
                                ruta,
                                "La contraparte tiene POR_CONFIRMAR en el origen de la llave '" + llave
                                        + "': el pack no puede estar en producción");
                    } else {
                        hallazgos.avisoEn(
                                archivo,
                                "V6",
                                ruta,
                                "La contraparte tiene POR_CONFIRMAR en el origen de la llave '" + llave
                                        + "', un campo crítico: impide pasar el pack a producción");
                    }
                }
            }
        }
    }
}
