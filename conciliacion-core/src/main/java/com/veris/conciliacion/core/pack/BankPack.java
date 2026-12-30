package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.Formula;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.exporterp.AsientoDeCobro;
import com.veris.conciliacion.core.exporterp.ColumnaContable;
import com.veris.conciliacion.core.exporterp.FormatoCsv;
import com.veris.conciliacion.core.exporterp.PlantillaContable;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDeshabilitado;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import com.veris.conciliacion.core.pack.LayoutDelPack.CuadrePorBloque;
import com.veris.conciliacion.core.pack.LayoutDelPack.Derivado;
import com.veris.conciliacion.core.pack.LayoutDelPack.FiltroDeExclusion;
import com.veris.conciliacion.core.pack.LayoutDelPack.MarcaPorArchivo;
import com.veris.conciliacion.core.pack.LayoutDelPack.Transformacion;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Un pack validado y compilado, inmutable (DOC-013 §3.1.6).
 *
 * <p>{@code config} es la serialización canónica de todo el pack: JSON con las claves ordenadas y sin comentarios.
 * Sobre ella se calcula la huella, y es lo que se guarda en {@code bank_packs.config}. Las vistas tipadas de cada
 * archivo se añaden con las piezas que las usan.
 *
 * @param ref identidad del pack desplegado
 * @param ambito liquidador o común
 * @param modo borrador o producción
 * @param config contenido compilado, en JSON canónico
 */
public record BankPack(BankPackRef ref, AmbitoPack ambito, ModoPack modo, String config) {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CARPETA_LAYOUTS = "layouts/";
    private static final String CAMPOS_CANONICOS = "campos-canonicos.yaml";
    private static final String MATCHING = "matching.yaml";
    private static final String BANK = "bank.yaml";
    private static final String CALCULOS = "calculos.yaml";
    private static final String CONTABILIZACION = "contabilizacion.yaml";
    private static final String COMMON = "common.yaml";
    private static final String NIVEL_DEBIL = "debil";
    private static final int FILA_DE_DATOS_CON_CABECERA = 2;
    private static final Map<String, DayOfWeek> DIAS = Map.of(
            "lunes", DayOfWeek.MONDAY,
            "martes", DayOfWeek.TUESDAY,
            "miercoles", DayOfWeek.WEDNESDAY,
            "miércoles", DayOfWeek.WEDNESDAY,
            "jueves", DayOfWeek.THURSDAY,
            "viernes", DayOfWeek.FRIDAY,
            "sabado", DayOfWeek.SATURDAY,
            "sábado", DayOfWeek.SATURDAY,
            "domingo", DayOfWeek.SUNDAY);

    /** Los layouts del pack, en orden de ruta. El pack ya pasó el esquema: cada uno tiene su id, su rol y sus campos. */
    public List<LayoutDelPack> layouts() {
        List<LayoutDelPack> layouts = new ArrayList<>();
        for (Map.Entry<String, JsonNode> archivo : archivos().properties()) {
            if (archivo.getKey().startsWith(CARPETA_LAYOUTS)) {
                layouts.add(layout(archivo.getKey(), archivo.getValue()));
            }
        }
        return List.copyOf(layouts);
    }

    /** Los campos canónicos, solo en el pack común. */
    public Optional<CamposCanonicos> camposCanonicos() {
        JsonNode arbol = archivos().path(CAMPOS_CANONICOS);
        return arbol.isMissingNode() ? Optional.empty() : Optional.of(CamposCanonicos.desde(arbol));
    }

    /**
     * Los niveles del cruce, en el orden del pack: la cascada los aplica así (DOC-013 §3.2.3). Un nivel débil siempre
     * pide la confirmación de una persona (V7).
     */
    public List<NivelDeCruce> nivelesDeCruce() {
        List<NivelDeCruce> niveles = new ArrayList<>();
        for (JsonNode nivel : archivos().path(MATCHING).path("matching").path("niveles")) {
            List<String> llaves = textos(nivel.path("llaves"));
            boolean debil = NIVEL_DEBIL.equals(Recorrido.texto(nivel.path("tipo")));
            niveles.add(new NivelDeCruce(
                    Recorrido.texto(nivel.path("id")),
                    debil,
                    llaves,
                    debil || nivel.path("requiere_validacion_manual").asBoolean(false),
                    nivel.path("varias_lineas").asBoolean(false),
                    margenDeFecha(nivel),
                    textos(nivel.path("unica_por")),
                    textos(nivel.path("con_dato"))));
        }
        return List.copyOf(niveles);
    }

    private static List<String> textos(JsonNode lista) {
        List<String> textos = new ArrayList<>();
        lista.forEach(texto -> textos.add(Recorrido.texto(texto)));
        return textos;
    }

    /** Los días de {@code tolerancias.fecha_dias}; vacío si el nivel no mira la fecha (AP-402). */
    private static OptionalInt margenDeFecha(JsonNode nivel) {
        JsonNode dias = nivel.path("tolerancias").path("fecha_dias");
        return dias.isMissingNode() ? OptionalInt.empty() : OptionalInt.of(dias.intValue());
    }

    /**
     * Los campos que el cruce compara en todos sus niveles, en su orden y sin repetir: las llaves; en un nivel con
     * margen de fecha, la fecha del vale, y los campos que exige además para conciliar.
     */
    public List<String> llavesDeCruce() {
        Set<String> llaves = new LinkedHashSet<>();
        nivelesDeCruce().forEach(nivel -> {
            llaves.addAll(nivel.llaves());
            if (nivel.margenDeFecha().isPresent()) {
                llaves.add(NivelDeCruce.FECHA_DEL_VALE);
            }
            llaves.addAll(nivel.unicaPor());
            llaves.addAll(nivel.conDato());
        });
        return List.copyOf(llaves);
    }

    /** La condición que da verdadero en un vale rechazado por el liquidador ({@code calculos.rechazos.condicion}). */
    public Optional<String> condicionDeRechazo() {
        return Optional.ofNullable(Recorrido.texto(archivos()
                        .path(CALCULOS)
                        .path("calculos")
                        .path("rechazos")
                        .path("condicion")))
                .filter(LayoutDelPack::confirmado);
    }

    /**
     * El catálogo de causales de rechazo del liquidador ({@code calculos.rechazos.catalogo_causales.causales};
     * AP-280). Vacío si el pack no lo trae o lo tiene por confirmar.
     */
    public Optional<CatalogoDeCausales> catalogoDeCausales() {
        JsonNode lista = archivos()
                .path(CALCULOS)
                .path("calculos")
                .path("rechazos")
                .path("catalogo_causales")
                .path("causales");
        if (!lista.isArray()) {
            return Optional.empty();
        }
        List<CatalogoDeCausales.Causal> causales = new ArrayList<>();
        for (JsonNode causal : lista) {
            causales.add(new CatalogoDeCausales.Causal(
                    Recorrido.texto(causal.path("codigo")),
                    Recorrido.texto(causal.path("descripcion")),
                    Recorrido.texto(causal.path("abreviada"))));
        }
        return Optional.of(CatalogoDeCausales.de(causales));
    }

    /** Las fórmulas que se verifican en cada voucher ({@code calculos.formulas} con {@code verificar: true}). */
    public List<Formula> formulasAVerificar() {
        List<Formula> formulas = new ArrayList<>();
        for (JsonNode formula : archivos().path(CALCULOS).path("calculos").path("formulas")) {
            String expresion = Recorrido.texto(formula.path("expresion"));
            if (formula.path("verificar").asBoolean(false)
                    && expresion != null
                    && LayoutDelPack.confirmado(expresion)) {
                formulas.add(new Formula(Recorrido.texto(formula.path("id")), expresion));
            }
        }
        return List.copyOf(formulas);
    }

    /**
     * Las plantillas del archivo al ERP ({@code contabilizacion.plantillas}). Una columna con la fuente
     * {@code POR_CONFIRMAR} toma su {@code fuente_provisional}, que V6 solo admite en borrador (AP-192).
     */
    public List<PlantillaContable> plantillasContables() {
        List<PlantillaContable> plantillas = new ArrayList<>();
        for (JsonNode plantilla :
                archivos().path(CONTABILIZACION).path("contabilizacion").path("plantillas")) {
            List<ColumnaContable> columnas = new ArrayList<>();
            for (JsonNode columna : plantilla.path("columnas")) {
                Optional<String> fuente = texto(columna.path("fuente")).filter(LayoutDelPack::confirmado);
                columnas.add(new ColumnaContable(
                        Recorrido.texto(columna.path("nombre")),
                        fuente.isPresent() ? fuente : texto(columna.path("fuente_provisional")),
                        texto(columna.path("formato"))));
            }
            plantillas.add(new PlantillaContable(
                    Recorrido.texto(plantilla.path("id")), Recorrido.texto(plantilla.path("tipo")), columnas));
        }
        return List.copyOf(plantillas);
    }

    /**
     * La plantilla del texto contable de un sobrante ({@code contabilizacion.sobrantes.texto_transaccion.template};
     * RB-23), si el pack la da: campos canónicos entre llaves.
     */
    public Optional<String> plantillaDelTextoDeSobrante() {
        return texto(archivos()
                        .path(CONTABILIZACION)
                        .path("contabilizacion")
                        .path("sobrantes")
                        .path("texto_transaccion")
                        .path("template"))
                .filter(LayoutDelPack::confirmado);
    }

    /**
     * Cómo se escribe el archivo al ERP ({@code contabilizacion.formato_csv}), si el pack lo da. Sin {@code cabecera},
     * el archivo no la lleva.
     */
    public Optional<FormatoCsv> formatoCsv() {
        JsonNode formato =
                archivos().path(CONTABILIZACION).path("contabilizacion").path("formato_csv");
        boolean cabecera = formato.path("cabecera").asBoolean(false);
        int decimalesMinimos = formato.path("decimales_minimos").asInt(Money.ESCALA);
        return texto(formato.path("delimitador"))
                .flatMap(delimitador -> texto(formato.path("decimal"))
                        .map(decimal -> new FormatoCsv(delimitador, decimal, cabecera, decimalesMinimos)));
    }

    /** Lo fijo del asiento de cobro ({@code contabilizacion.asiento_cobro}; AP-494), si el pack lo da completo. */
    public Optional<AsientoDeCobro> asientoDeCobro() {
        JsonNode asiento =
                archivos().path(CONTABILIZACION).path("contabilizacion").path("asiento_cobro");
        List<String> valores = new ArrayList<>();
        Recorrido.textos(asiento, (ruta, valor) -> valores.add(valor));
        if (valores.isEmpty() || !valores.stream().allMatch(LayoutDelPack::confirmado)) {
            return Optional.empty();
        }
        JsonNode lineas = asiento.path("lineas");
        return Optional.of(new AsientoDeCobro(
                Recorrido.texto(asiento.path("texto")),
                Recorrido.texto(asiento.path("texto_error")),
                Recorrido.texto(asiento.path("tipo_contrapartida")),
                lineaDeCobro(lineas.path("banco")),
                lineaDeCobro(lineas.path("comision")),
                lineaDeCobro(lineas.path("conciliados")),
                lineaDeCobro(lineas.path("sin_conciliar")),
                lineaDeCobro(lineas.path("sin_importe"))));
    }

    private static AsientoDeCobro.Linea lineaDeCobro(JsonNode linea) {
        return new AsientoDeCobro.Linea(
                Recorrido.texto(linea.path("tipo_cuenta")),
                Recorrido.texto(linea.path("cuenta")),
                Recorrido.texto(linea.path("departamento")),
                texto(linea.path("columna_j")),
                texto(linea.path("columna_k")),
                texto(linea.path("tipo_transaccion")));
    }

    /** El día de la semana que cierra el corte ({@code calendario.corte.dia}), si el pack lo da. */
    public Optional<DayOfWeek> diaDeCorte() {
        String dia = Recorrido.texto(
                archivos().path(BANK).path("calendario").path("corte").path("dia"));
        return Optional.ofNullable(dia).map(DIAS::get);
    }

    /**
     * El valor por omisión de los parámetros del pack común ({@code parametros} de {@code common.yaml}), que usan sus
     * layouts con {@code parametro('nombre')} hasta que sean editables (D-9; HU-054; AP-190). Vacío en un liquidador.
     */
    public Map<String, Valor> parametros() {
        Map<String, Valor> parametros = new TreeMap<>();
        archivos()
                .path(COMMON)
                .path("parametros")
                .properties()
                .forEach(parametro -> parametros.put(
                        parametro.getKey(), valor(parametro.getValue().path("valor"))));
        return Map.copyOf(parametros);
    }

    /** Las marcas del liquidador ({@code banco.marcas}). */
    public List<String> marcas() {
        List<String> marcas = new ArrayList<>();
        archivos().path(BANK).path("banco").path("marcas").forEach(marca -> marcas.add(Recorrido.texto(marca)));
        return List.copyOf(marcas);
    }

    private JsonNode archivos() {
        return JSON.readTree(config).path("archivos");
    }

    private static LayoutDelPack layout(String ruta, JsonNode arbol) {
        JsonNode layout = arbol.path("layout");
        RolLayout rol = RolLayout.de(Recorrido.texto(layout.path("rol")))
                .orElseThrow(() -> new IllegalStateException("El layout " + ruta + " no tiene un rol válido"));
        return new LayoutDelPack(
                ruta,
                Recorrido.texto(layout.path("id")),
                rol,
                texto(arbol.path("fuente").path("patron_nombre")),
                deshabilitados(arbol.path("fuente").path("archivos_deshabilitados")),
                campos(arbol.path("campos")),
                archivo(arbol.path("archivo")),
                filtros(arbol.path("filtros_exclusion")),
                derivados(arbol.path("derivados")),
                cuadre(arbol.path("cuadre_por_bloque")));
    }

    private static List<CampoDelLayout> campos(JsonNode campos) {
        List<CampoDelLayout> lista = new ArrayList<>();
        for (JsonNode campo : campos) {
            List<Transformacion> transformaciones = new ArrayList<>();
            for (JsonNode transformacion : campo.path("transformaciones")) {
                Map<String, String> parametros = new TreeMap<>();
                transformacion
                        .path("parametros")
                        .properties()
                        .forEach(parametro -> parametros.put(
                                parametro.getKey(), parametro.getValue().asString("")));
                transformaciones.add(new Transformacion(Recorrido.texto(transformacion.path("tipo")), parametros));
            }
            lista.add(new CampoDelLayout(
                    campo.path("origen").asString(""),
                    texto(campo.path("origen_provisional")),
                    Recorrido.texto(campo.path("destino")),
                    Recorrido.texto(campo.path("tipo")),
                    texto(campo.path("formato_origen")),
                    campo.path("obligatorio").asBoolean(false),
                    campo.path("dato_personal").asBoolean(false),
                    campo.path("opcional").asBoolean(false),
                    transformaciones));
        }
        return lista;
    }

    private static List<ArchivoDeshabilitado> deshabilitados(JsonNode reglas) {
        List<ArchivoDeshabilitado> lista = new ArrayList<>();
        for (JsonNode regla : reglas) {
            lista.add(new ArchivoDeshabilitado(
                    Recorrido.texto(regla.path("patron_nombre")), Recorrido.texto(regla.path("motivo"))));
        }
        return lista;
    }

    private static ArchivoDelLayout archivo(JsonNode archivo) {
        boolean tieneCabecera = archivo.path("tiene_cabecera").asBoolean(false);
        JsonNode hoja = archivo.path("hoja");
        JsonNode fila = archivo.path("fila_inicio_datos");
        List<MarcaPorArchivo> marcas = new ArrayList<>();
        for (JsonNode regla : archivo.path("marca_por_archivo")) {
            marcas.add(new MarcaPorArchivo(
                    Recorrido.texto(regla.path("patron_nombre")), Recorrido.texto(regla.path("marca"))));
        }
        int filaPorOmision = tieneCabecera ? FILA_DE_DATOS_CON_CABECERA : 1;
        return new ArchivoDelLayout(
                archivo.path("formato").asString(""),
                texto(archivo.path("formato_provisional")),
                hoja.isInt() ? Optional.of(hoja.intValue()) : Optional.empty(),
                fila.isInt() ? fila.intValue() : filaPorOmision,
                tieneCabecera,
                marcas);
    }

    private static List<FiltroDeExclusion> filtros(JsonNode filtros) {
        List<FiltroDeExclusion> lista = new ArrayList<>();
        for (JsonNode filtro : filtros) {
            lista.add(new FiltroDeExclusion(
                    Recorrido.texto(filtro.path("id")),
                    Recorrido.texto(filtro.path("condicion")),
                    Recorrido.texto(filtro.path("motivo")),
                    filtro.path("afecta_totales").asBoolean(false)));
        }
        return lista;
    }

    private static List<Derivado> derivados(JsonNode derivados) {
        List<Derivado> lista = new ArrayList<>();
        for (JsonNode derivado : derivados) {
            lista.add(new Derivado(
                    Recorrido.texto(derivado.path("destino")), Recorrido.texto(derivado.path("expresion"))));
        }
        return lista;
    }

    private static Optional<CuadrePorBloque> cuadre(JsonNode cuadre) {
        if (cuadre.isMissingNode()) {
            return Optional.empty();
        }
        List<String> importes = new ArrayList<>();
        cuadre.path("importes").forEach(importe -> importes.add(Recorrido.texto(importe)));
        JsonNode detalle = cuadre.path("tipo_detalle");
        List<String> tiposDetalle = new ArrayList<>();
        if (detalle.isArray()) {
            detalle.forEach(tipo -> tiposDetalle.add(Recorrido.texto(tipo)));
        } else {
            tiposDetalle.add(Recorrido.texto(detalle));
        }
        return Optional.of(new CuadrePorBloque(
                Recorrido.texto(cuadre.path("campo_tipo")),
                Recorrido.texto(cuadre.path("tipo_inicio")),
                tiposDetalle,
                Recorrido.texto(cuadre.path("tipo_total")),
                importes,
                cuadre.path("sin_rechazados").asBoolean(false),
                Optional.of(cuadre.path("campo_fecha_pago"))
                        .filter(campo -> !campo.isMissingNode())
                        .map(Recorrido::texto)));
    }

    /** Un valor de parámetro ya validado por el esquema: texto, verdadero o falso, o una lista de textos. */
    private static Valor valor(JsonNode nodo) {
        if (nodo.isBoolean()) {
            return Valor.booleano(nodo.booleanValue());
        }
        if (nodo.isArray()) {
            List<Valor> elementos = new ArrayList<>();
            nodo.forEach(elemento -> elementos.add(Valor.texto(elemento.stringValue())));
            return Valor.lista(elementos);
        }
        return Valor.texto(nodo.stringValue());
    }

    private static Optional<String> texto(JsonNode nodo) {
        return nodo.isString() ? Optional.of(nodo.stringValue()) : Optional.empty();
    }
}
