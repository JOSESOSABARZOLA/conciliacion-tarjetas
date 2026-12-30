package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.calculation.Formula;
import com.veris.conciliacion.core.calculation.ReglaDeRechazo;
import com.veris.conciliacion.core.calculation.VerificacionDeFormulas;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Contexto;
import com.veris.conciliacion.core.expresiones.EvaluacionFallida;
import com.veris.conciliacion.core.expresiones.Expresion;
import com.veris.conciliacion.core.expresiones.ExpresionNoValida;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import com.veris.conciliacion.core.pack.LayoutDelPack.CuadrePorBloque;
import com.veris.conciliacion.core.pack.LayoutDelPack.FiltroDeExclusion;
import com.veris.conciliacion.core.pack.LayoutDelPack.Transformacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.Anotacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.LiquidacionNormalizada;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.VoucherNormalizado;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * El parser declarativo (DOC-013 §3.1.3): aplica un layout a una hoja ya leída y da sus vouchers en campos canónicos,
 * con el registro original y el valor original de lo transformado (HU-015 a HU-017). No conoce bancos: todo lo que
 * hace sale del layout y de los campos canónicos del pack común.
 *
 * <p>Por cada fila, en este orden: sigue los bloques del cuadre, aplica los filtros de exclusión, aparta los tipos de
 * registro desconocidos y transforma el detalle. Un valor que no se puede transformar deja la fila observada, con su
 * motivo y sin su contenido.
 */
public final class Normalizer {

    /**
     * Lo que se normaliza.
     *
     * @param rechazo la condición de rechazo del pack: los vales que la cumplen no están en el total de su bloque si el
     *     cuadre lo dice (AP-409)
     * @param formulas las que el pack verifica en cada vale: si un bloque no cuadra, dicen qué vales revisar (AP-541)
     */
    public record Entrada(
            LayoutDelPack layout,
            CamposCanonicos campos,
            List<String> llavesDeCruce,
            Map<String, Valor> parametros,
            String nombreArchivo,
            HojaLeida hoja,
            ReglaDeRechazo rechazo,
            List<Formula> formulas) {}

    static final String CAMPO_MARCA = "marca";
    static final String CAMPO_LIQUIDACION = "numero_liquidacion";
    static final String CAMPO_BRUTO = "valor_total";
    static final String CAMPO_COMISION = "comision";
    static final String CAMPO_IVA = "iva";
    static final String CAMPO_RENTA = "retencion_renta";
    static final String CAMPO_NETO = "valor_pago";

    private static final String TIPO_DECIMAL = "decimal";
    private static final String TIPO_FECHA = "fecha";
    private static final String TIPO_ENUM = "enum";
    private static final Pattern SOLO_DIGITOS = Pattern.compile("[0-9]+");
    private static final Pattern CEROS_A_LA_IZQUIERDA = Pattern.compile("^0+(?=[0-9])");
    private static final Pattern CERO = Pattern.compile("0+(\\.0+)?");

    private final EvaluadorExpresiones evaluador;

    public Normalizer(EvaluadorExpresiones evaluador) {
        this.evaluador = evaluador;
    }

    /**
     * @throws LecturaNoValida si la estructura del archivo no es la del layout, o una expresión del layout no compila
     */
    public ResultadoNormalizacion normalizar(Entrada entrada) {
        LayoutDelPack layout = entrada.layout();
        Map<String, Integer> posiciones = posiciones(layout, entrada.hoja());
        Map<String, TipoValor> tipos = entrada.campos().tiposDeExpresion();
        List<Map.Entry<FiltroDeExclusion, Expresion>> filtros = new ArrayList<>();
        for (FiltroDeExclusion filtro : layout.filtros()) {
            filtros.add(Map.entry(filtro, compilar(filtro.condicion(), tipos)));
        }
        Map<String, Expresion> derivados = new LinkedHashMap<>();
        layout.derivados()
                .forEach(derivado -> derivados.put(derivado.destino(), compilar(derivado.expresion(), tipos)));
        Optional<String> marcaDelArchivo = layout.archivo().marcaDe(entrada.nombreArchivo());

        Optional<CampoDelLayout> campoFechaPago = layout.cuadre()
                .flatMap(CuadrePorBloque::campoFechaPago)
                .flatMap(destino -> layout.campos().stream()
                        .filter(campo -> campo.destino().equals(destino))
                        .findFirst());
        Acumulado acumulado = new Acumulado(layout.cuadre(), campoFechaPago, entrada.campos());
        VerificacionDeFormulas formulas = new VerificacionDeFormulas(evaluador, entrada.formulas(), tipos);
        for (HojaLeida.Fila fila : entrada.hoja().filas()) {
            Map<String, String> textos = textosPorDestino(layout, posiciones, fila);
            acumulado.seguirBloques(fila.linea(), textos);
            Optional<FiltroDeExclusion> filtro;
            try {
                filtro = excluye(filtros, textos, entrada);
            } catch (EvaluacionFallida e) {
                acumulado.observar(new Anotacion(fila.linea(), "Un filtro no se pudo evaluar: " + e.getMessage()));
                continue;
            }
            if (filtro.isPresent()) {
                acumulado.excluir(filtro.get().id());
            } else if (!acumulado.esDetalle(textos)) {
                acumulado.apartar(new Anotacion(
                        fila.linea(),
                        "Tipo de registro '" + acumulado.tipoDe(textos) + "' desconocido: se aparta (CA-016-04)"));
            } else {
                detalle(fila, textos, entrada, derivados, marcaDelArchivo, posiciones, formulas, acumulado);
            }
        }
        acumulado.cerrar();
        return acumulado.resultado(entrada.hoja().filas().size());
    }

    /**
     * Los campos canónicos pedidos, leídos del registro original de un voucher con las mismas conversiones que al
     * normalizarlo: lo usa el cálculo, que toma del registro original lo que el modelo no tiene en columnas (AP-188).
     * Un campo que no se puede convertir queda vacío.
     *
     * @param raw el registro original, por nombre de columna
     * @param destinos los campos canónicos que se quieren
     */
    public static Map<String, Valor> camposDelRegistro(
            LayoutDelPack layout, CamposCanonicos campos, Map<String, String> raw, Set<String> destinos) {
        Map<String, Valor> valores = new HashMap<>();
        for (CampoDelLayout campo : layout.campos()) {
            if (!destinos.contains(campo.destino()) || campo.columna().isEmpty()) {
                continue;
            }
            try {
                valores.put(
                        campo.destino(),
                        convertir(campo, raw.get(campo.columna().get()), campos, List.of(), new HashMap<>()));
            } catch (IllegalArgumentException | DateTimeException e) {
                valores.put(campo.destino(), Valor.Nulo.VALOR);
            }
        }
        return valores;
    }

    private void detalle(
            HojaLeida.Fila fila,
            Map<String, String> textos,
            Entrada entrada,
            Map<String, Expresion> derivados,
            Optional<String> marcaDelArchivo,
            Map<String, Integer> posiciones,
            VerificacionDeFormulas formulas,
            Acumulado acumulado) {
        Map<String, Valor> campos = new LinkedHashMap<>();
        Map<String, String> originales = new TreeMap<>();
        List<String> motivos = new ArrayList<>();
        for (CampoDelLayout campo : entrada.layout().campos()) {
            if (CamposCanonicos.IGNORAR.equals(campo.destino())
                    || campo.columna().filter(posiciones::containsKey).isEmpty()) {
                continue;
            }
            String texto = textos.get(campo.destino());
            try {
                Valor valor = convertir(campo, texto, entrada.campos(), entrada.llavesDeCruce(), originales);
                if (valor == Valor.Nulo.VALOR && campo.obligatorio()) {
                    motivos.add("El campo " + NombresDeCampos.de(campo.destino()) + " es obligatorio y viene vacío");
                }
                campos.put(campo.destino(), valor);
            } catch (IllegalArgumentException | DateTimeException e) {
                motivos.add(NombresDeCampos.de(campo.destino()) + ": " + e.getMessage());
            }
        }
        if (!campos.containsKey(CAMPO_MARCA) || campos.get(CAMPO_MARCA) == Valor.Nulo.VALOR) {
            campos.put(CAMPO_MARCA, marcaDelArchivo.map(Valor::texto).orElse(Valor.Nulo.VALOR));
        }
        for (Map.Entry<String, Expresion> derivado : derivados.entrySet()) {
            try {
                campos.put(derivado.getKey(), derivado.getValue().evaluar(contexto(campos::get, entrada)));
            } catch (EvaluacionFallida e) {
                motivos.add(derivado.getKey() + ": " + e.getMessage());
            }
        }
        columnaSinTitulo(entrada, fila)
                .ifPresent(columna ->
                        motivos.add("Hay datos en la columna " + columna + ", que no tiene título en la cabecera"));
        boolean suma = acumulado.sumarAlBloque(campos, entrada.rechazo());
        if (!motivos.isEmpty()) {
            acumulado.ilegibleEnElBloque();
            acumulado.observar(new Anotacion(fila.linea(), String.join("; ", motivos)));
            return;
        }
        if (suma) {
            incoherencia(formulas.incumplidas(campos), entrada.formulas())
                    .ifPresent(motivo -> acumulado.incoherenteEnElBloque(new Anotacion(fila.linea(), motivo)));
        }
        Map<String, String> raw = raw(entrada.layout(), entrada.hoja(), fila);
        acumulado.agregar(new VoucherNormalizado(fila.linea(), campos, raw, originales, huella(raw)));
    }

    /** Qué fórmulas del pack no cumple un vale, con palabras; vacío si las cumple todas. */
    private static Optional<String> incoherencia(List<String> incumplidas, List<Formula> formulas) {
        if (incumplidas.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Sus cifras no cumplen: "
                + formulas.stream()
                        .filter(formula -> incumplidas.contains(formula.id()))
                        .map(formula -> NombresDeCampos.enLaFormula(formula.expresion()))
                        .collect(Collectors.joining("; ")));
    }

    /** El valor canónico de un campo; anota el original si una transformación lo cambió. */
    private static Valor convertir(
            CampoDelLayout campo,
            String texto,
            CamposCanonicos campos,
            List<String> llaves,
            Map<String, String> originales) {
        String limpio = texto == null ? "" : texto.strip();
        for (Transformacion transformacion : campo.transformaciones()) {
            limpio = transformar(transformacion, limpio);
        }
        if (limpio.isEmpty()) {
            return Valor.Nulo.VALOR;
        }
        return switch (campo.tipo()) {
            case TIPO_DECIMAL -> Valor.numero(importe(limpio).valor());
            case TIPO_FECHA -> Valor.fecha(fecha(limpio, campo));
            case TIPO_ENUM -> Valor.texto(admitido(limpio, campo, campos));
            default -> {
                String valor = llaves.contains(campo.destino())
                                && SOLO_DIGITOS.matcher(limpio).matches()
                        ? CEROS_A_LA_IZQUIERDA.matcher(limpio).replaceFirst("")
                        : limpio;
                if (!valor.equals(texto)) {
                    originales.put(campo.destino(), texto);
                }
                yield Valor.texto(valor);
            }
        };
    }

    /** Un valor de un campo {@code enum} tiene que ser uno de los admitidos por su campo canónico. */
    private static String admitido(String valor, CampoDelLayout campo, CamposCanonicos campos) {
        if (!campos.admite(campo.destino(), valor)) {
            throw new IllegalArgumentException("'" + valor + "' no es un valor admitido");
        }
        return valor;
    }

    private static String transformar(Transformacion transformacion, String texto) {
        return switch (transformacion.tipo()) {
            case "trim" -> texto.strip();
            // La fecha llega como número AAAAMMDD; la conversión la hace el tipo fecha con ese formato
            case "numero_a_fecha" -> texto;
            case "regex_extraer" -> extraer(transformacion, texto);
            case "ultimos_n_digitos" -> ultimos(transformacion, texto);
            default ->
                throw new LecturaNoValida(
                        "La transformación '" + transformacion.tipo() + "' del layout todavía no está implementada");
        };
    }

    /**
     * El grupo de la primera coincidencia de {@code patron} (el 1, salvo que {@code grupo} diga otro); vacío si no hay
     * coincidencia. Lo usa, por ejemplo, el estado de cuenta para sacar del concepto el número de la liquidación (AP-226).
     */
    private static String extraer(Transformacion transformacion, String texto) {
        String patron = Optional.ofNullable(transformacion.parametros().get("patron"))
                .orElseThrow(() -> new LecturaNoValida("La transformación regex_extraer del layout no tiene patron"));
        int grupo = Integer.parseInt(transformacion.parametros().getOrDefault("grupo", "1"));
        Matcher coincidencia = Pattern.compile(patron).matcher(texto);
        return coincidencia.find() ? coincidencia.group(grupo) : "";
    }

    /** Los últimos {@code n} caracteres, o el texto entero si es más corto (DIN-11: los 5 dígitos de la liquidación). */
    private static String ultimos(Transformacion transformacion, String texto) {
        int cuantos = Integer.parseInt(Optional.ofNullable(
                        transformacion.parametros().get("n"))
                .orElseThrow(() -> new LecturaNoValida("La transformación ultimos_n_digitos del layout no tiene n")));
        return texto.length() <= cuantos ? texto : texto.substring(texto.length() - cuantos);
    }

    private static Money importe(String texto) {
        try {
            return Money.de(texto);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("'" + texto + "' no es un importe con 2 decimales como máximo");
        }
    }

    private static LocalDate fecha(String texto, CampoDelLayout campo) {
        String formato = campo.transformaciones().stream()
                .filter(transformacion -> "numero_a_fecha".equals(transformacion.tipo()))
                .map(transformacion -> transformacion.parametros().get("formato"))
                .findFirst()
                .or(campo::formatoOrigen)
                .orElse("AAAA-MM-DD");
        DateTimeFormatter formateador = DateTimeFormatter.ofPattern(
                        formato.replace("AAAA", "uuuu").replace("DD", "dd"))
                .withResolverStyle(ResolverStyle.STRICT);
        try {
            return LocalDate.parse(texto, formateador);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("'" + texto + "' no es una fecha " + formato);
        }
    }

    /**
     * El primer filtro que cumple la fila. Cada campo llega con su tipo; uno que no se puede convertir llega vacío.
     *
     * @throws EvaluacionFallida si un filtro no se puede evaluar en esta fila
     */
    private Optional<FiltroDeExclusion> excluye(
            List<Map.Entry<FiltroDeExclusion, Expresion>> filtros, Map<String, String> textos, Entrada entrada) {
        Map<String, CampoDelLayout> porDestino = new HashMap<>();
        entrada.layout().campos().forEach(campo -> porDestino.putIfAbsent(campo.destino(), campo));
        Contexto contexto =
                contexto(nombre -> paraFiltro(porDestino.get(nombre), textos.get(nombre), entrada), entrada);
        for (Map.Entry<FiltroDeExclusion, Expresion> filtro : filtros) {
            if (filtro.getValue().cumple(contexto)) {
                return Optional.of(filtro.getKey());
            }
        }
        return Optional.empty();
    }

    private static Valor paraFiltro(CampoDelLayout campo, String texto, Entrada entrada) {
        if (campo == null || texto == null) {
            return Valor.Nulo.VALOR;
        }
        try {
            return convertir(campo, texto, entrada.campos(), List.of(), new HashMap<>());
        } catch (IllegalArgumentException | DateTimeException e) {
            return Valor.Nulo.VALOR;
        }
    }

    private static Contexto contexto(Function<String, Valor> campos, Entrada entrada) {
        return new Contexto() {
            @Override
            public Valor campo(String nombre) {
                Valor valor = campos.apply(nombre);
                return valor == null ? Valor.Nulo.VALOR : valor;
            }

            @Override
            public Valor parametro(String clave) {
                Valor valor = entrada.parametros().get(clave);
                if (valor == null) {
                    throw new EvaluacionFallida("No existe el parámetro '" + clave + "'");
                }
                return valor;
            }

            @Override
            public boolean esDiaHabil(LocalDate fecha) {
                throw new EvaluacionFallida("La normalización no usa el calendario hábil");
            }
        };
    }

    private Expresion compilar(String texto, Map<String, TipoValor> tipos) {
        try {
            return evaluador.compilar(texto, tipos);
        } catch (ExpresionNoValida e) {
            throw new LecturaNoValida("Una expresión del layout no compila: " + e.getMessage());
        }
    }

    /**
     * Comprueba la cabecera de un archivo con la de su layout: tiene que traer exactamente sus columnas, sin que importe
     * el orden (CA-015-03). Una columna opcional puede faltar; si viene, cuenta como las demás (AP-412). Los lectores la aplican en cuanto leen la fila de la cabecera, para no leer entero un archivo
     * que se va a rechazar (AP-341); {@link #normalizar} la vuelve a aplicar, así que es la regla que manda.
     *
     * @param cabecera los títulos de la fila de la cabecera, tal como se leyeron
     * @throws LecturaNoValida si al archivo le falta una columna del layout o trae una de más
     */
    public static void comprobarCabecera(LayoutDelPack layout, List<String> cabecera) {
        if (!layout.archivo().tieneCabecera()) {
            return;
        }
        List<String> esperadas = columnas(layout);
        List<String> titulos = cabecera.stream().map(String::strip).toList();
        Set<String> faltan = new LinkedHashSet<>(esperadas);
        titulos.forEach(faltan::remove);
        layout.campos().stream()
                .filter(CampoDelLayout::opcional)
                .forEach(campo -> campo.columna().ifPresent(faltan::remove));
        Set<String> sobran = new LinkedHashSet<>(titulos);
        sobran.removeIf(nombre -> nombre.isEmpty() || esperadas.contains(nombre));
        if (!faltan.isEmpty() || !sobran.isEmpty()) {
            throw new LecturaNoValida("La cabecera no es la del layout " + layout.id() + ": faltan " + faltan
                    + " y sobran " + sobran + " (CA-015-03)");
        }
    }

    /** La posición de cada columna del layout, después de comprobar la cabecera. */
    private static Map<String, Integer> posiciones(LayoutDelPack layout, HojaLeida hoja) {
        Map<String, Integer> posiciones = new HashMap<>();
        List<String> esperadas = columnas(layout);
        if (!layout.archivo().tieneCabecera()) {
            for (String origen : esperadas) {
                posiciones.put(origen, Integer.parseInt(origen) - 1);
            }
            return posiciones;
        }
        comprobarCabecera(layout, hoja.cabecera());
        List<String> cabecera = hoja.cabecera().stream().map(String::strip).toList();
        for (String origen : esperadas) {
            int posicion = cabecera.indexOf(origen);
            // Solo falta si es opcional (AP-412): sin posición, la columna no se lee
            if (posicion >= 0) {
                posiciones.put(origen, posicion);
            }
        }
        return posiciones;
    }

    private static List<String> columnas(LayoutDelPack layout) {
        return layout.campos().stream()
                .flatMap(campo -> campo.columna().stream())
                .toList();
    }

    /**
     * La primera columna, desde 1, en la que la fila trae un dato sin título en la cabecera: un dato así no es de
     * ninguna columna del layout y la fila puede estar desplazada (AP-263). Vacío si no hay ninguno o si el archivo no
     * tiene cabecera.
     */
    private static Optional<Integer> columnaSinTitulo(Entrada entrada, HojaLeida.Fila fila) {
        if (!entrada.layout().archivo().tieneCabecera()) {
            return Optional.empty();
        }
        List<String> cabecera = entrada.hoja().cabecera();
        for (int posicion = 0; posicion < fila.celdas().size(); posicion++) {
            boolean sinTitulo =
                    posicion >= cabecera.size() || cabecera.get(posicion).isBlank();
            if (sinTitulo && !fila.celdas().get(posicion).isBlank()) {
                return Optional.of(posicion + 1);
            }
        }
        return Optional.empty();
    }

    private static Map<String, String> textosPorDestino(
            LayoutDelPack layout, Map<String, Integer> posiciones, HojaLeida.Fila fila) {
        Map<String, String> textos = new HashMap<>();
        for (CampoDelLayout campo : layout.campos()) {
            Integer posicion = campo.columna().map(posiciones::get).orElse(null);
            if (posicion != null && !CamposCanonicos.IGNORAR.equals(campo.destino())) {
                textos.put(campo.destino(), fila.celda(posicion));
            }
        }
        return textos;
    }

    /** El registro original por nombre de columna, sin las columnas con datos personales (AP-188, decisión 3). */
    private static Map<String, String> raw(LayoutDelPack layout, HojaLeida hoja, HojaLeida.Fila fila) {
        Set<String> personales = new LinkedHashSet<>();
        layout.campos().stream()
                .filter(CampoDelLayout::datoPersonal)
                .forEach(campo -> campo.columna().ifPresent(personales::add));
        Map<String, String> raw = new TreeMap<>();
        for (int i = 0; i < Math.max(hoja.cabecera().size(), fila.celdas().size()); i++) {
            String nombre = i < hoja.cabecera().size() ? hoja.cabecera().get(i).strip() : Integer.toString(i + 1);
            if (!personales.contains(nombre)) {
                raw.put(nombre, fila.celda(i));
            }
        }
        return raw;
    }

    /** SHA-256 del registro original en orden de columna; sin datos personales, así que no los revela. */
    private static String huella(Map<String, String> raw) {
        StringBuilder texto = new StringBuilder();
        raw.forEach((nombre, valor) ->
                texto.append(nombre).append('=').append(valor).append('\u001f'));
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256")
                            .digest(texto.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }

    /** Lo que se va juntando al recorrer las filas: vouchers, exclusiones, anotaciones y el estado del bloque. */
    private static final class Acumulado {

        private final Optional<CuadrePorBloque> cuadre;
        private final Optional<CampoDelLayout> campoFechaPago;
        private final CamposCanonicos campos;
        private final Map<List<String>, LocalDate> fechasDePago = new HashMap<>();
        private final Set<List<String>> conFechasDePagoDistintas = new HashSet<>();
        private final List<VoucherNormalizado> vouchers = new ArrayList<>();
        private final Map<String, Integer> excluidos = new TreeMap<>();
        private final List<Anotacion> apartados = new ArrayList<>();
        private final List<Anotacion> observadas = new ArrayList<>();
        private final List<String> descuadres = new ArrayList<>();
        private final List<Anotacion> avisos = new ArrayList<>();
        private final Map<String, Money> declarados = new LinkedHashMap<>();
        private final Map<String, Money> rechazados = new LinkedHashMap<>();
        private Map<String, Money> sumasDelBloque;
        private final List<Anotacion> porRevisar = new ArrayList<>();
        private final List<Anotacion> incoherentesDelBloque = new ArrayList<>();
        private boolean conIlegiblesElBloque;
        private int rechazadosDelBloque;
        private int lineaDelBloque;
        private Optional<LocalDate> fechaPagoDelBloque = Optional.empty();
        private int registrosDeDetalle;

        Acumulado(Optional<CuadrePorBloque> cuadre, Optional<CampoDelLayout> campoFechaPago, CamposCanonicos campos) {
            this.cuadre = cuadre;
            this.campoFechaPago = campoFechaPago;
            this.campos = campos;
        }

        String tipoDe(Map<String, String> textos) {
            return cuadre.map(c -> textos.getOrDefault(c.campoTipo(), "").strip())
                    .orElse("");
        }

        boolean esDetalle(Map<String, String> textos) {
            return cuadre.map(c -> c.tiposDetalle().contains(tipoDe(textos))).orElse(true);
        }

        /** Abre un bloque en su registro de inicio y lo comprueba en su registro de total. */
        void seguirBloques(int linea, Map<String, String> textos) {
            if (cuadre.isEmpty()) {
                return;
            }
            String tipo = tipoDe(textos);
            if (cuadre.get().tiposDetalle().contains(tipo)) {
                registrosDeDetalle++;
            }
            if (tipo.equals(cuadre.get().tipoInicio())) {
                if (sumasDelBloque != null) {
                    descuadres.add("El bloque de la línea " + lineaDelBloque + " no tiene registro de total");
                }
                sumasDelBloque = new LinkedHashMap<>();
                cuadre.get().importes().forEach(importe -> sumasDelBloque.put(importe, Money.CERO));
                rechazadosDelBloque = 0;
                incoherentesDelBloque.clear();
                conIlegiblesElBloque = false;
                lineaDelBloque = linea;
                fechaPagoDelBloque = fechaDePago(linea, textos);
            } else if (tipo.equals(cuadre.get().tipoTotal())) {
                comprobarTotal(linea, textos);
                fechaPagoDelBloque = Optional.empty();
            }
        }

        /**
         * La fecha de pago que declara el registro de inicio (AP-285), con la conversión de su columna en el layout.
         * Vacía si el layout no la pide, o si viene vacía o en cero; si no es una fecha, además se avisa. La fila sigue
         * excluida por su filtro: no se observa, porque cada fila acaba en un solo sitio (CA-016-02).
         */
        private Optional<LocalDate> fechaDePago(int linea, Map<String, String> textos) {
            if (campoFechaPago.isEmpty()) {
                return Optional.empty();
            }
            CampoDelLayout campo = campoFechaPago.get();
            String texto = textos.getOrDefault(campo.destino(), "").strip();
            if (texto.isEmpty() || CERO.matcher(texto).matches()) {
                return Optional.empty();
            }
            try {
                return convertir(campo, texto, campos, List.of(), new HashMap<>()) instanceof Valor.Fecha fecha
                        ? Optional.of(fecha.valor())
                        : Optional.empty();
            } catch (IllegalArgumentException | DateTimeException e) {
                avisos.add(new Anotacion(
                        linea,
                        "La fecha de pago del registro de inicio no es una fecha: su liquidación queda sin ella"));
                return Optional.empty();
            }
        }

        private void comprobarTotal(int linea, Map<String, String> textos) {
            if (sumasDelBloque == null) {
                descuadres.add("El total de la línea " + linea + " no tiene registro de inicio");
                return;
            }
            List<String> diferencias = new ArrayList<>();
            for (Map.Entry<String, Money> suma : sumasDelBloque.entrySet()) {
                String declarado = textos.getOrDefault(suma.getKey(), "").strip();
                String campo = "«" + NombresDeCampos.de(suma.getKey()) + "»";
                try {
                    Money total = Money.de(declarado);
                    declarados.merge(suma.getKey(), total, Money::mas);
                    if (total.compareTo(suma.getValue()) != 0) {
                        diferencias.add("en " + campo + " el total es " + total + " y los vales"
                                + aparteDeLosRechazados() + " suman " + suma.getValue() + " (diferencia "
                                + total.menos(suma.getValue()) + ")");
                    }
                } catch (IllegalArgumentException e) {
                    diferencias.add("el total de " + campo + " no es un importe");
                }
            }
            if (!diferencias.isEmpty()) {
                porRevisar.addAll(incoherentesDelBloque);
                descuadres.add("Bloque de las líneas " + lineaDelBloque + " a " + linea + ": "
                        + String.join("; ", diferencias) + sinFilasQueSenalar());
            }
            sumasDelBloque = null;
        }

        /** Si ningún vale se ve mal por separado, lo dice: no se puede saber cuál es (AP-541). */
        private String sinFilasQueSenalar() {
            return incoherentesDelBloque.isEmpty() && !conIlegiblesElBloque
                    ? ". Ningún vale del bloque tiene un error a la vista: tiene que revisarlo el liquidador"
                    : "";
        }

        private String aparteDeLosRechazados() {
            return rechazadosDelBloque == 0
                    ? ""
                    : ", sin los rechazados por el liquidador (" + rechazadosDelBloque + "),";
        }

        void ilegibleEnElBloque() {
            conIlegiblesElBloque = true;
        }

        void incoherenteEnElBloque(Anotacion vale) {
            incoherentesDelBloque.add(vale);
        }

        /**
         * Suma un vale a su bloque. Uno que rechazó el liquidador va aparte si el total del bloque no lo suma (AP-409).
         *
         * @return si suma en el total de un bloque
         */
        boolean sumarAlBloque(Map<String, Valor> campos, ReglaDeRechazo rechazo) {
            if (sumasDelBloque == null) {
                if (cuadre.isPresent()) {
                    descuadres.add("Hay registros de detalle fuera de un bloque");
                }
                return false;
            }
            boolean aparte = cuadre.get().sinRechazados() && rechazo.esRechazo(campos);
            if (aparte) {
                rechazadosDelBloque++;
            }
            Map<String, Money> sumas = aparte ? rechazados : sumasDelBloque;
            for (String importe : cuadre.get().importes()) {
                if (campos.get(importe) instanceof Valor.Numero numero) {
                    sumas.merge(importe, Money.exacto(numero.valor()), Money::mas);
                }
            }
            return !aparte;
        }

        void cerrar() {
            if (sumasDelBloque != null) {
                descuadres.add("El bloque de la línea " + lineaDelBloque + " no tiene registro de total");
            }
        }

        void excluir(String filtro) {
            excluidos.merge(filtro, 1, Integer::sum);
        }

        void apartar(Anotacion anotacion) {
            apartados.add(anotacion);
        }

        void observar(Anotacion anotacion) {
            observadas.add(anotacion);
        }

        void agregar(VoucherNormalizado voucher) {
            vouchers.add(voucher);
            fechaPagoDelBloque.ifPresent(fecha -> anotarFechaDePago(claveDeLiquidacion(voucher), fecha));
        }

        /** Una liquidación con bloques que declaran fechas de pago distintas se queda sin ninguna, y se avisa. */
        private void anotarFechaDePago(List<String> liquidacion, LocalDate fecha) {
            LocalDate anterior = fechasDePago.putIfAbsent(liquidacion, fecha);
            if (anterior != null && !anterior.equals(fecha) && conFechasDePagoDistintas.add(liquidacion)) {
                avisos.add(new Anotacion(
                        lineaDelBloque,
                        "El bloque declara otra fecha de pago para una liquidación que ya tenía una: queda sin ella"));
            }
        }

        private static List<String> claveDeLiquidacion(VoucherNormalizado voucher) {
            return List.of(
                    voucher.texto(CAMPO_LIQUIDACION).orElse(""),
                    voucher.texto(CAMPO_MARCA).orElse(""));
        }

        ResultadoNormalizacion resultado(int leidos) {
            return new ResultadoNormalizacion(
                    leidos,
                    vouchers,
                    liquidaciones(),
                    excluidos,
                    apartados,
                    observadas,
                    List.copyOf(new LinkedHashSet<>(descuadres)),
                    cuadre.map(
                            c -> new ResultadoNormalizacion.TotalDeclarado(registrosDeDetalle, declarados, rechazados)),
                    avisos,
                    porRevisar);
        }

        private List<LiquidacionNormalizada> liquidaciones() {
            Map<List<String>, List<VoucherNormalizado>> grupos = new LinkedHashMap<>();
            for (VoucherNormalizado voucher : vouchers) {
                grupos.computeIfAbsent(claveDeLiquidacion(voucher), c -> new ArrayList<>())
                        .add(voucher);
            }
            List<LiquidacionNormalizada> liquidaciones = new ArrayList<>();
            grupos.forEach((clave, delGrupo) -> liquidaciones.add(new LiquidacionNormalizada(
                    clave.get(0),
                    clave.get(1).isEmpty() ? Optional.empty() : Optional.of(clave.get(1)),
                    delGrupo.size(),
                    suma(delGrupo, CAMPO_BRUTO),
                    suma(delGrupo, CAMPO_COMISION),
                    suma(delGrupo, CAMPO_IVA),
                    suma(delGrupo, CAMPO_RENTA),
                    suma(delGrupo, CAMPO_NETO),
                    conFechasDePagoDistintas.contains(clave)
                            ? Optional.empty()
                            : Optional.ofNullable(fechasDePago.get(clave)))));
            return liquidaciones;
        }

        private static Money suma(List<VoucherNormalizado> vouchers, String campo) {
            return vouchers.stream()
                    .map(voucher -> voucher.importe(campo))
                    .flatMap(Optional::stream)
                    .reduce(Money.CERO, Money::mas);
        }
    }
}
