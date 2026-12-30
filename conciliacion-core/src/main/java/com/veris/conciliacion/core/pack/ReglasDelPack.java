package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Las validaciones de significado de un pack (DOC-013 §3.1.7): V2, V3, V4, V5, V7, V9, V11 y V12, más VF-20
 * (TECHNICAL_DESIGN §8.2) y la unicidad de {@code layout.id}. V6 y V10 están en {@link PendientesDelPack}; V8, que
 * necesita el registro de plugins, se comprueba al desplegar.
 */
final class ReglasDelPack {

    /** Versiones del esquema que admite el motor: la actual (N) y la anterior (N−1), si existe (DOC-013 §3.1.2). */
    static final Set<Integer> VERSIONES_ESQUEMA = Set.of(1);

    static final String POR_CONFIRMAR = "POR_CONFIRMAR";

    private static final Pattern IDENTIFICADOR = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern CONSTANTE = Pattern.compile("'[^']*'|-?[0-9]+(\\.[0-9]+)?");
    private static final Set<String> CLAVES_PROHIBIDAS_EN_CRUCE = Set.of("ecuacion_control", "estados");
    private static final String MARCA = "marca";
    private static final String NIVELES = "/matching/niveles/";
    private static final String CAMPO_MARCA = "marca";
    private static final String TIPO_FECHA = "fecha";

    private ReglasDelPack() {}

    /** Qué es la fuente de una columna de plantilla (V4). */
    enum ClaseFuente {
        CANONICO,
        CONSTANTE,
        POR_CONFIRMAR,
        DESCONOCIDO,
        EXPRESION
    }

    static ClaseFuente claseDeFuente(String fuente, CamposCanonicos campos) {
        if (POR_CONFIRMAR.equals(fuente)) {
            return ClaseFuente.POR_CONFIRMAR;
        }
        if (IDENTIFICADOR.matcher(fuente).matches()) {
            return campos.existe(fuente) ? ClaseFuente.CANONICO : ClaseFuente.DESCONOCIDO;
        }
        return CONSTANTE.matcher(fuente).matches() ? ClaseFuente.CONSTANTE : ClaseFuente.EXPRESION;
    }

    /** Las listas de campos canónicos de un nivel de cruce: sus llaves y lo que exige además para conciliar (AP-542). */
    private static final List<String> CAMPOS_DEL_NIVEL = List.of("llaves", "unica_por", "con_dato");

    /** Los campos que comparan los niveles de cruce del pack: sus llaves y, si tienen margen de fecha, la del vale. */
    static Set<String> llavesDeCruce(PackLeido pack) {
        Set<String> llaves = new TreeSet<>();
        JsonNode niveles = pack.arbol(TipoArchivo.MATCHING).path("matching").path("niveles");
        for (int i = 0; i < niveles.size(); i++) {
            for (String lista : CAMPOS_DEL_NIVEL) {
                niveles.get(i).path(lista).forEach(campo -> llaves.add(Recorrido.texto(campo)));
            }
            if (niveles.get(i).path("tolerancias").has("fecha_dias")) {
                llaves.add(NivelDeCruce.FECHA_DEL_VALE);
            }
        }
        return llaves;
    }

    /** V2 y V9, que se comprueban aunque el pack no cumpla sus esquemas. */
    static void estructurales(PackLeido pack, Hallazgos hallazgos) {
        v2Versiones(pack, hallazgos);
        if (pack.contenido().ambito() == AmbitoPack.LIQUIDADOR) {
            v2Carpeta(pack, hallazgos);
            v9(pack, hallazgos);
        }
    }

    /** El resto, sobre un pack que ya cumple sus esquemas. {@code comun} es nulo al validar el propio común. */
    static void semanticas(PackLeido pack, PackLeido comun, CamposCanonicos campos, Hallazgos hallazgos) {
        layoutsUnicos(pack, hallazgos);
        v3Layouts(pack, campos, hallazgos);
        v11(pack, hallazgos);
        if (pack.contenido().ambito() == AmbitoPack.LIQUIDADOR) {
            v3Cruce(pack, campos, hallazgos);
            v3Calculos(pack, campos, hallazgos);
            v4(pack, campos, hallazgos);
            v5(pack, hallazgos);
            v7(pack, hallazgos);
            v12(pack, comun, hallazgos);
            vf20(pack, hallazgos);
        }
    }

    private static void v2Versiones(PackLeido pack, Hallazgos hallazgos) {
        List<TipoArchivo> conVersion = pack.contenido().ambito() == AmbitoPack.LIQUIDADOR
                ? List.of(TipoArchivo.BANK)
                : List.of(TipoArchivo.COMMON, TipoArchivo.CAMPOS_CANONICOS, TipoArchivo.FERIADOS);
        for (TipoArchivo tipo : conVersion) {
            for (Map.Entry<String, JsonNode> archivo : pack.de(tipo)) {
                JsonNode version = archivo.getValue().path("schema_version");
                if (version.isInt() && !VERSIONES_ESQUEMA.contains(version.intValue())) {
                    hallazgos.error(
                            "V2",
                            archivo.getKey(),
                            "/schema_version",
                            "La versión de esquema " + version.intValue() + " no está admitida; el motor admite "
                                    + VERSIONES_ESQUEMA);
                }
            }
        }
    }

    private static void v2Carpeta(PackLeido pack, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.BANK).ifPresent(bank -> {
            JsonNode id = bank.getValue().path("banco").path("id");
            String carpeta = pack.contenido().carpeta();
            if (id.isString() && !id.stringValue().equals(carpeta)) {
                hallazgos.error(
                        "V2",
                        bank.getKey(),
                        "/banco/id",
                        "banco.id es '" + id.stringValue() + "' y la carpeta es '" + carpeta
                                + "': tienen que ser iguales");
            }
        });
    }

    private static void v9(PackLeido pack, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.MATCHING)
                .ifPresent(matching -> Recorrido.propiedades(matching.getValue(), (ruta, nombre) -> {
                    if (CLAVES_PROHIBIDAS_EN_CRUCE.contains(nombre)) {
                        hallazgos.error(
                                "V9",
                                matching.getKey(),
                                Recorrido.hijo(ruta, nombre),
                                "matching.yaml no puede declarar '" + nombre
                                        + "': la ecuación de control y los estados son del núcleo (D-6)");
                    }
                }));
    }

    private static void layoutsUnicos(PackLeido pack, Hallazgos hallazgos) {
        Map<String, String> vistos = new HashMap<>();
        for (Map.Entry<String, JsonNode> layout : pack.de(TipoArchivo.LAYOUT)) {
            String id = Recorrido.texto(layout.getValue().path("layout").path("id"));
            String anterior = vistos.putIfAbsent(id, layout.getKey());
            if (anterior != null) {
                hallazgos.error(
                        "V1",
                        layout.getKey(),
                        "/layout/id",
                        "layout.id '" + id + "' ya lo usa " + anterior + ": tiene que ser único en el pack");
            }
        }
    }

    private static void v3Layouts(PackLeido pack, CamposCanonicos campos, Hallazgos hallazgos) {
        for (Map.Entry<String, JsonNode> layout : pack.de(TipoArchivo.LAYOUT)) {
            String archivo = layout.getKey();
            JsonNode arbol = layout.getValue();
            JsonNode columnas = arbol.path("campos");
            for (int i = 0; i < columnas.size(); i++) {
                String destino = Recorrido.texto(columnas.get(i).path("destino"));
                if (!CamposCanonicos.IGNORAR.equals(destino)) {
                    canonico(destino, archivo, "/campos/" + i + "/destino", campos, hallazgos);
                    if (columnas.get(i).path("opcional").asBoolean(false)) {
                        // Una columna que se usa no puede faltar: solo es opcional lo que no se lee (AP-412)
                        hallazgos.error(
                                "V3",
                                archivo,
                                "/campos/" + i + "/opcional",
                                "solo una columna con destino 'ignorar' puede ser opcional, y esta va a '" + destino
                                        + "'");
                    }
                }
            }
            JsonNode derivados = arbol.path("derivados");
            for (int i = 0; i < derivados.size(); i++) {
                canonico(
                        Recorrido.texto(derivados.get(i).path("destino")),
                        archivo,
                        "/derivados/" + i + "/destino",
                        campos,
                        hallazgos);
            }
            JsonNode union = arbol.path("union").path("llaves");
            for (int i = 0; i < union.size(); i++) {
                canonico(Recorrido.texto(union.get(i)), archivo, "/union/llaves/" + i, campos, hallazgos);
            }
            v3Cuadre(arbol.path("cuadre_por_bloque"), columnas, archivo, campos, hallazgos);
            v3MarcaPorArchivo(pack, arbol.path("archivo").path("marca_por_archivo"), archivo, campos, hallazgos);
        }
    }

    /**
     * El campo del tipo de registro y los importes del cuadre por bloque son campos canónicos (AP-188 b). El de la fecha
     * de pago, además, es un campo de tipo fecha del layout, porque se lee con la conversión de su columna (AP-285).
     */
    private static void v3Cuadre(
            JsonNode cuadre, JsonNode columnas, String archivo, CamposCanonicos campos, Hallazgos hallazgos) {
        if (cuadre.isMissingNode()) {
            return;
        }
        canonico(
                Recorrido.texto(cuadre.path("campo_tipo")),
                archivo,
                "/cuadre_por_bloque/campo_tipo",
                campos,
                hallazgos);
        JsonNode importes = cuadre.path("importes");
        for (int i = 0; i < importes.size(); i++) {
            canonico(Recorrido.texto(importes.get(i)), archivo, "/cuadre_por_bloque/importes/" + i, campos, hallazgos);
        }
        JsonNode fechaPago = cuadre.path("campo_fecha_pago");
        if (!fechaPago.isMissingNode() && !esCampoFecha(Recorrido.texto(fechaPago), columnas)) {
            hallazgos.error(
                    "V3",
                    archivo,
                    "/cuadre_por_bloque/campo_fecha_pago",
                    "'" + Recorrido.texto(fechaPago) + "' no es un campo de tipo fecha de este layout");
        }
    }

    private static boolean esCampoFecha(String destino, JsonNode columnas) {
        for (JsonNode columna : columnas) {
            if (destino.equals(Recorrido.texto(columna.path("destino")))
                    && TIPO_FECHA.equals(Recorrido.texto(columna.path("tipo")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * La marca por archivo (AP-188 a) es un valor del campo canónico {@code marca} y una de las marcas del liquidador.
     */
    private static void v3MarcaPorArchivo(
            PackLeido pack, JsonNode reglas, String archivo, CamposCanonicos campos, Hallazgos hallazgos) {
        JsonNode marcasDelBanco = pack.arbol(TipoArchivo.BANK).path("banco").path("marcas");
        for (int i = 0; i < reglas.size(); i++) {
            String marca = Recorrido.texto(reglas.get(i).path("marca"));
            String ruta = "/archivo/marca_por_archivo/" + i + "/marca";
            if (!campos.admite(CAMPO_MARCA, marca)) {
                hallazgos.error("V3", archivo, ruta, "'" + marca + "' no es un valor del campo canónico marca");
            } else if (!contiene(marcasDelBanco, marca)) {
                hallazgos.error("V3", archivo, ruta, "'" + marca + "' no es una de las marcas de banco.marcas");
            }
        }
    }

    private static boolean contiene(JsonNode lista, String valor) {
        for (JsonNode elemento : lista) {
            if (valor.equals(Recorrido.texto(elemento))) {
                return true;
            }
        }
        return false;
    }

    private static void v3Cruce(PackLeido pack, CamposCanonicos campos, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.MATCHING).ifPresent(matching -> {
            JsonNode niveles = matching.getValue().path("matching").path("niveles");
            for (int i = 0; i < niveles.size(); i++) {
                for (String lista : CAMPOS_DEL_NIVEL) {
                    JsonNode delNivel = niveles.get(i).path(lista);
                    for (int j = 0; j < delNivel.size(); j++) {
                        canonico(
                                Recorrido.texto(delNivel.get(j)),
                                matching.getKey(),
                                NIVELES + i + "/" + lista + "/" + j,
                                campos,
                                hallazgos);
                    }
                }
                if (niveles.get(i).path("tolerancias").has("fecha_dias")) {
                    canonico(
                            NivelDeCruce.FECHA_DEL_VALE,
                            matching.getKey(),
                            NIVELES + i + "/tolerancias/fecha_dias",
                            campos,
                            hallazgos);
                }
                for (Map.Entry<String, JsonNode> transformacion :
                        niveles.get(i).path("transformacion_llave").properties()) {
                    canonico(
                            transformacion.getKey(),
                            matching.getKey(),
                            Recorrido.hijo(NIVELES + i + "/transformacion_llave", transformacion.getKey()),
                            campos,
                            hallazgos);
                }
            }
        });
    }

    private static void v3Calculos(PackLeido pack, CamposCanonicos campos, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.CALCULOS).ifPresent(calculos -> {
            JsonNode raiz = calculos.getValue().path("calculos");
            JsonNode exclusiones = raiz.path("exclusiones_valor");
            for (int i = 0; i < exclusiones.size(); i++) {
                for (String propiedad : List.of("campo", "usar_en_su_lugar")) {
                    canonico(
                            Recorrido.texto(exclusiones.get(i).path(propiedad)),
                            calculos.getKey(),
                            "/calculos/exclusiones_valor/" + i + "/" + propiedad,
                            campos,
                            hallazgos);
                }
            }
            JsonNode causal = raiz.path("rechazos").path("columna_causal");
            if (causal.isString()) {
                canonico(
                        causal.stringValue(),
                        calculos.getKey(),
                        "/calculos/rechazos/columna_causal",
                        campos,
                        hallazgos);
            }
        });
    }

    private static void canonico(
            String nombre, String archivo, String ruta, CamposCanonicos campos, Hallazgos hallazgos) {
        if (!campos.existe(nombre)) {
            hallazgos.error(
                    "V3", archivo, ruta, "'" + nombre + "' no es un campo canónico de common/campos-canonicos.yaml");
        }
    }

    private static void v4(PackLeido pack, CamposCanonicos campos, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.CONTABILIZACION).ifPresent(contabilizacion -> {
            JsonNode plantillas =
                    contabilizacion.getValue().path("contabilizacion").path("plantillas");
            for (int i = 0; i < plantillas.size(); i++) {
                JsonNode columnas = plantillas.get(i).path("columnas");
                for (int j = 0; j < columnas.size(); j++) {
                    String ruta = "/contabilizacion/plantillas/" + i + "/columnas/" + j;
                    for (String campo : List.of("fuente", "fuente_provisional")) {
                        String fuente = Recorrido.texto(columnas.get(j).path(campo));
                        if (fuente != null && claseDeFuente(fuente, campos) == ClaseFuente.DESCONOCIDO) {
                            hallazgos.error(
                                    "V4",
                                    contabilizacion.getKey(),
                                    ruta + "/" + campo,
                                    "'" + fuente + "' no es un campo canónico, una constante ni una expresión");
                        }
                    }
                }
            }
        });
    }

    private static void v5(PackLeido pack, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.CALCULOS).ifPresent(calculos -> {
            JsonNode impuestos = calculos.getValue().path("calculos").path("impuestos");
            for (String impuesto : List.of("iva", "retencion_renta")) {
                vigencias(impuestos.path(impuesto), "/calculos/impuestos/" + impuesto, calculos.getKey(), hallazgos);
            }
        });
    }

    /**
     * Las vigencias de una lista: {@code effective_from} inclusivo, {@code effective_to} exclusivo y nulo si sigue
     * vigente; sin solapes ni huecos, y solo la última abierta (DOC-013 §3.1.5). Con una fecha por confirmar no se
     * pueden comprobar: V6 la informa.
     */
    private static void vigencias(JsonNode lista, String ruta, String archivo, Hallazgos hallazgos) {
        record Tramo(int indice, LocalDate desde, LocalDate hasta) {}
        List<Tramo> tramos = new ArrayList<>();
        for (int i = 0; i < lista.size(); i++) {
            JsonNode vigencia = lista.get(i);
            String desde = Recorrido.texto(vigencia.path("effective_from"));
            JsonNode hasta = vigencia.path("effective_to");
            if (POR_CONFIRMAR.equals(desde) || POR_CONFIRMAR.equals(Recorrido.texto(hasta))) {
                return;
            }
            try {
                LocalDate inicio = LocalDate.parse(desde);
                LocalDate fin = hasta.isNull() ? null : LocalDate.parse(hasta.stringValue());
                if (fin != null && !inicio.isBefore(fin)) {
                    hallazgos.error(
                            "V5", archivo, ruta + "/" + i, "effective_from tiene que ser anterior a effective_to");
                    return;
                }
                tramos.add(new Tramo(i, inicio, fin));
            } catch (DateTimeParseException e) {
                hallazgos.error("V5", archivo, ruta + "/" + i, "Fecha no válida: " + e.getParsedString());
                return;
            }
        }
        tramos.sort(Comparator.comparing(Tramo::desde));
        for (int k = 0; k + 1 < tramos.size(); k++) {
            Tramo actual = tramos.get(k);
            Tramo siguiente = tramos.get(k + 1);
            if (actual.hasta() == null) {
                hallazgos.error(
                        "V5",
                        archivo,
                        ruta + "/" + actual.indice(),
                        "Solo la última vigencia puede quedar abierta (effective_to nulo)");
            } else if (!actual.hasta().equals(siguiente.desde())) {
                hallazgos.error(
                        "V5",
                        archivo,
                        ruta + "/" + siguiente.indice(),
                        (actual.hasta().isBefore(siguiente.desde()) ? "Hueco" : "Solape") + " entre la vigencia que"
                                + " termina el " + actual.hasta() + " y la que empieza el " + siguiente.desde());
            }
        }
    }

    private static void v7(PackLeido pack, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.MATCHING).ifPresent(matching -> {
            JsonNode niveles = matching.getValue().path("matching").path("niveles");
            for (int i = 0; i < niveles.size(); i++) {
                JsonNode nivel = niveles.get(i);
                JsonNode manual = nivel.path("requiere_validacion_manual");
                boolean debil = "debil".equals(Recorrido.texto(nivel.path("tipo")));
                if (debil && !(manual.isBoolean() && manual.booleanValue())) {
                    hallazgos.error(
                            "V7",
                            matching.getKey(),
                            NIVELES + i + "/requiere_validacion_manual",
                            "Un nivel débil exige validación de una persona: requiere_validacion_manual: true (D-3)");
                }
            }
        });
    }

    private static void v11(PackLeido pack, Hallazgos hallazgos) {
        for (Map.Entry<String, JsonNode> layout : pack.de(TipoArchivo.LAYOUT)) {
            JsonNode cabecera = layout.getValue().path("layout");
            String rol = Recorrido.texto(cabecera.path("rol"));
            JsonNode inmutable = cabecera.path("inmutable");
            if ("estado_cuenta".equals(rol) && !(inmutable.isBoolean() && inmutable.booleanValue())) {
                hallazgos.error(
                        "V11",
                        layout.getKey(),
                        "/layout/inmutable",
                        "Un estado de cuenta es inmutable: inmutable: true (PAC-17)");
            }
            if ("complemento_liquidacion".equals(rol)
                    && layout.getValue().path("union").path("llaves").isEmpty()) {
                hallazgos.error(
                        "V11",
                        layout.getKey(),
                        "/union",
                        "Un complemento de liquidación declara las llaves de su unión: union.llaves");
            }
        }
    }

    private static void v12(PackLeido pack, PackLeido comun, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.BANK).ifPresent(bank -> {
            String referencia =
                    Recorrido.texto(bank.getValue().path("calendario").path("feriados_ref"));
            String ruta = referencia.substring("common/".length());
            if (comun.tipos().get(ruta) != TipoArchivo.FERIADOS) {
                hallazgos.error(
                        "V12",
                        bank.getKey(),
                        "/calendario/feriados_ref",
                        "'" + referencia + "' no es un calendario de feriados del pack común");
            }
        });
    }

    private static void vf20(PackLeido pack, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.MATCHING).ifPresent(matching -> {
            JsonNode niveles = matching.getValue().path("matching").path("niveles");
            for (int i = 0; i < niveles.size(); i++) {
                JsonNode llaves = niveles.get(i).path("llaves");
                for (int j = 0; j < llaves.size(); j++) {
                    if (MARCA.equals(Recorrido.texto(llaves.get(j)))) {
                        hallazgos.error(
                                "VF-20",
                                matching.getKey(),
                                NIVELES + i + "/llaves/" + j,
                                "La marca no es llave de cruce: se reclasifica (TECHNICAL_DESIGN §8.2)");
                    }
                }
            }
        });
    }
}
