package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.expresiones.EvaluadorPropio;
import com.veris.conciliacion.core.expresiones.ExpresionNoValida;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 *   <li><b>V10:</b> cada expresión se compila con el evaluador propio (DEC-009, DEC-061) contra los campos
 *       canónicos y sus tipos. Una que no compila, o una condición que no da verdadero o falso, deshabilita el pack
 *       en cualquier modo (DEC-009 p. 5).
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

    /** Dónde hay una expresión en cada tipo de archivo, y si es una condición, que tiene que dar verdadero o falso. */
    private record LugarDeExpresion(Pattern ruta, boolean condicion) {
        static LugarDeExpresion condicion(String ruta) {
            return new LugarDeExpresion(Pattern.compile(ruta), true);
        }

        static LugarDeExpresion valor(String ruta) {
            return new LugarDeExpresion(Pattern.compile(ruta), false);
        }
    }

    private static final Map<TipoArchivo, List<LugarDeExpresion>> EXPRESIONES = Map.of(
            TipoArchivo.BANK, List.of(LugarDeExpresion.condicion("/alertas/\\d+/condicion")),
            TipoArchivo.LAYOUT,
                    List.of(
                            LugarDeExpresion.condicion("/filtros_exclusion/\\d+/condicion"),
                            LugarDeExpresion.valor("/derivados/\\d+/expresion"),
                            LugarDeExpresion.condicion("/validaciones/\\d+/regla")),
            TipoArchivo.MATCHING,
                    List.of(
                            LugarDeExpresion.valor("/matching/niveles/\\d+/transformacion_llave/.+"),
                            LugarDeExpresion.condicion("/matching/pendientes_legitimos/\\d+/condicion")),
            TipoArchivo.CALCULOS,
                    List.of(
                            LugarDeExpresion.condicion("/calculos/formulas/\\d+/expresion"),
                            LugarDeExpresion.condicion("/calculos/rechazos/condicion")));

    private static final EvaluadorExpresiones EVALUADOR = new EvaluadorPropio();

    private static final Pattern ORIGEN = Pattern.compile("/campos/(\\d+)/origen");
    private static final Pattern FUENTE_PLANTILLA =
            Pattern.compile("/contabilizacion/plantillas/\\d+/columnas/\\d+/fuente");

    private PendientesDelPack() {}

    /**
     * Revisa todos los archivos del pack. En un liquidador revisa además los layouts del pack común: el origen de una
     * llave de cruce por confirmar en la contraparte es un campo crítico de este pack.
     */
    static void revisar(PackLeido pack, PackLeido comun, CamposCanonicos campos, ModoPack modo, Hallazgos hallazgos) {
        Map<String, TipoValor> tipos = campos.tiposDeExpresion();
        Set<String> llaves =
                pack.contenido().ambito() == AmbitoPack.LIQUIDADOR ? ReglasDelPack.llavesDeCruce(pack) : Set.of();
        for (Map.Entry<String, JsonNode> archivo : pack.arboles().entrySet()) {
            TipoArchivo tipo = pack.tipos().get(archivo.getKey());
            Recorrido.textos(archivo.getValue(), (ruta, valor) -> {
                if (ReglasDelPack.POR_CONFIRMAR.equals(valor)) {
                    boolean critico = esCritico(tipo, ruta, archivo.getValue(), llaves);
                    porConfirmar(archivo.getKey(), ruta, critico, modo, hallazgos);
                } else {
                    lugarDeExpresion(tipo, ruta, valor, campos)
                            .ifPresent(lugar -> compilar(archivo.getKey(), ruta, valor, lugar, tipos, hallazgos));
                }
            });
        }
        if (comun != null) {
            llavesPorConfirmarEnElComun(comun, llaves, modo, hallazgos);
        }
        provisionales(pack, modo, hallazgos);
    }

    /**
     * V6 sobre los valores provisionales (AP-188, decisión 2): un nombre de columna o un formato provisional solo vale
     * junto a un {@code POR_CONFIRMAR} y en borrador, para leer datos sintéticos. En producción deshabilita el pack.
     */
    private static void provisionales(PackLeido pack, ModoPack modo, Hallazgos hallazgos) {
        for (Map.Entry<String, JsonNode> layout : pack.de(TipoArchivo.LAYOUT)) {
            JsonNode columnas = layout.getValue().path("campos");
            for (int i = 0; i < columnas.size(); i++) {
                provisional(layout.getKey(), "/campos/" + i, "origen", columnas.get(i), modo, hallazgos);
            }
            provisional(
                    layout.getKey(), "/archivo", "formato", layout.getValue().path("archivo"), modo, hallazgos);
        }
        for (Map.Entry<String, JsonNode> contabilizacion : pack.de(TipoArchivo.CONTABILIZACION)) {
            JsonNode plantillas =
                    contabilizacion.getValue().path("contabilizacion").path("plantillas");
            for (int i = 0; i < plantillas.size(); i++) {
                JsonNode columnas = plantillas.get(i).path("columnas");
                for (int j = 0; j < columnas.size(); j++) {
                    String ruta = "/contabilizacion/plantillas/" + i + "/columnas/" + j;
                    provisional(contabilizacion.getKey(), ruta, "fuente", columnas.get(j), modo, hallazgos);
                }
            }
        }
    }

    private static void provisional(
            String archivo, String ruta, String campo, JsonNode nodo, ModoPack modo, Hallazgos hallazgos) {
        String provisional = Recorrido.texto(nodo.path(campo + "_provisional"));
        if (provisional == null) {
            return;
        }
        String donde = ruta + "/" + campo + "_provisional";
        if (!ReglasDelPack.POR_CONFIRMAR.equals(Recorrido.texto(nodo.path(campo)))) {
            hallazgos.error(
                    "V6",
                    archivo,
                    donde,
                    "Un " + campo + " provisional solo vale junto a un " + campo + " POR_CONFIRMAR");
        } else if (modo == ModoPack.PRODUCCION) {
            hallazgos.error(
                    "V6",
                    archivo,
                    donde,
                    "El " + campo + " provisional '" + provisional
                            + "' es solo para datos sintéticos: el pack no puede estar en producción");
        } else {
            hallazgos.aviso(
                    "V6",
                    archivo,
                    donde,
                    "Se lee con el " + campo + " provisional '" + provisional
                            + "' hasta que la fuente lo confirme (AP-188, decisión 2)");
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

    private static Optional<LugarDeExpresion> lugarDeExpresion(
            TipoArchivo tipo, String ruta, String valor, CamposCanonicos campos) {
        if (tipo == TipoArchivo.CONTABILIZACION
                && FUENTE_PLANTILLA.matcher(ruta).matches()) {
            return ReglasDelPack.claseDeFuente(valor, campos) == ReglasDelPack.ClaseFuente.EXPRESION
                    ? Optional.of(new LugarDeExpresion(FUENTE_PLANTILLA, false))
                    : Optional.empty();
        }
        return EXPRESIONES.getOrDefault(tipo, List.of()).stream()
                .filter(lugar -> lugar.ruta().matcher(ruta).matches())
                .findFirst();
    }

    /** V10: la expresión compila y, si es una condición, da verdadero o falso. */
    private static void compilar(
            String archivo,
            String ruta,
            String texto,
            LugarDeExpresion lugar,
            Map<String, TipoValor> tipos,
            Hallazgos hallazgos) {
        try {
            TipoValor resultado = EVALUADOR.compilar(texto, tipos).tipo();
            boolean daBooleano = resultado == TipoValor.BOOLEANO || resultado == TipoValor.DESCONOCIDO;
            if (lugar.condicion() && !daBooleano) {
                hallazgos.error(
                        "V10", archivo, ruta, "La condición tiene que dar verdadero o falso, y da " + resultado);
            }
        } catch (ExpresionNoValida e) {
            hallazgos.error("V10", archivo, ruta, "La expresión no compila: " + e.getMessage());
        }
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
