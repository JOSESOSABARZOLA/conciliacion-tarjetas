package com.veris.conciliacion.batch.excel;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * El diseño completo de una hoja de {@link LibroDeSalida}: título, anchos, colores por fila y por celda, total, filtro e
 * impresión. Solo cambia la forma: los valores, los encabezados y su orden son los de la hoja. Los colores los decide
 * quien arma la hoja, con los datos del dominio, y se escriben fijos en cada celda: ni fórmulas ni formato condicional
 * (AP-286). Una hoja sin diseño se escribe como siempre.
 *
 * <p>Las filas se cuentan desde cero en {@code Hoja.filas()}, sin el título ni el encabezado; las columnas se nombran por
 * su encabezado.
 *
 * @param anchos en caracteres; la columna que falta se calcula con su encabezado
 * @param columnasFijas cuántas quedan a la vista al desplazarse, además del encabezado
 * @param lineas una línea fina bajo cada fila
 * @param altoEncabezado en puntos
 * @param filasDeTotal van al final de la hoja, fuera del filtro y de la cebra
 * @param tintesDeFila el de toda la fila
 * @param tintesDeCelda pesa más que el de su fila
 * @param conAjuste las columnas con el texto en varias líneas, alineado arriba
 * @param marcas el borde grueso a la izquierda de la primera celda de la fila
 * @param totalALaIzquierda la etiqueta del total a la izquierda, aunque su columna vaya centrada
 */
public record Diseno(
        Optional<Titulo> titulo,
        Map<String, Integer> anchos,
        int columnasFijas,
        boolean filtro,
        boolean cebra,
        boolean cuadricula,
        boolean lineas,
        boolean vertical,
        int altoEncabezado,
        String colorDePestana,
        Set<Integer> filasDeTotal,
        Map<Integer, Tinte> tintesDeFila,
        Map<Celda, Tinte> tintesDeCelda,
        Set<String> centradas,
        Set<String> conAjuste,
        Set<String> enNegrita,
        Map<Integer, Tono> marcas,
        boolean totalALaIzquierda) {

    static final String AZUL_OSCURO = "05243F";
    static final String AZUL = "276CF0";
    static final String GRIS_CLARO = "F5F6F8";
    static final String AZUL_CLARO = "E6EEFD";
    static final String GRIS = "5B6573";

    private static final int ANCHO_MINIMO = 10;
    private static final int ANCHO_MAXIMO = 28;
    private static final int HOLGURA = 3;

    /** El papel de una fila o de una celda, con los colores del panel. */
    public enum Tono {
        NEUTRO(AZUL_OSCURO, null),
        DESTACADO(AZUL_OSCURO, AZUL_CLARO),
        IDENTIFICACION(AZUL_OSCURO, GRIS_CLARO),
        EXITO("1B7F3B", "E5F4EA"),
        AVISO("8A5A00", "FFF4D6"),
        ERROR("B42318", "FDE8E7"),
        APAGADO(GRIS, "EEF0F3");

        private final String texto;
        private final String fondo;

        Tono(String texto, String fondo) {
            this.texto = texto;
            this.fondo = fondo;
        }

        String texto() {
            return texto;
        }

        /** Nulo si no lleva fondo. */
        String fondo() {
            return fondo;
        }

        public Tinte normal() {
            return new Tinte(this, false, false);
        }

        public Tinte enNegrita() {
            return new Tinte(this, true, false);
        }

        /** El color del texto, sobre el fondo que ya tenga la celda. */
        public Tinte soloTexto() {
            return new Tinte(this, false, true);
        }
    }

    /** Cómo se pinta un tono en una celda. */
    public record Tinte(Tono tono, boolean negrita, boolean soloTexto) {}

    /** Una celda de {@code filas()}. */
    public record Celda(int fila, int columna) {}

    public record Titulo(String titulo, String subtitulo) {}

    public Diseno {
        anchos = Map.copyOf(anchos);
        filasDeTotal = Set.copyOf(filasDeTotal);
        tintesDeFila = Map.copyOf(tintesDeFila);
        tintesDeCelda = Map.copyOf(tintesDeCelda);
        centradas = Set.copyOf(centradas);
        conAjuste = Set.copyOf(conAjuste);
        enNegrita = Set.copyOf(enNegrita);
        marcas = Map.copyOf(marcas);
    }

    int ancho(String encabezado) {
        return anchos.getOrDefault(encabezado, anchoPara(encabezado.length()));
    }

    /** El ancho de una columna cuyo texto más largo tiene esas letras. */
    public static int anchoPara(int largo) {
        return Math.clamp(largo + HOLGURA, ANCHO_MINIMO, ANCHO_MAXIMO);
    }

    public static Constructor con(String colorDePestana) {
        return new Constructor(colorDePestana);
    }

    /** Arma el diseño a la vez que las filas, cuando se conocen sus índices y su dominio. */
    public static final class Constructor {

        private static final int ALTO_DEL_ENCABEZADO = 32;

        private final String colorDePestana;
        private final Map<String, Integer> anchos = new HashMap<>();
        private final Set<Integer> filasDeTotal = new HashSet<>();
        private final Map<Integer, Tinte> tintesDeFila = new HashMap<>();
        private final Map<Celda, Tinte> tintesDeCelda = new HashMap<>();
        private final Set<String> centradas = new HashSet<>();
        private final Set<String> conAjuste = new HashSet<>();
        private final Set<String> enNegrita = new HashSet<>();
        private final Map<Integer, Tono> marcas = new HashMap<>();
        private Optional<Titulo> titulo = Optional.empty();
        private int columnasFijas;
        private boolean filtro;
        private boolean cebra;
        private boolean cuadricula = true;
        private boolean lineas;
        private boolean vertical;
        private boolean totalALaIzquierda;
        private int altoEncabezado = ALTO_DEL_ENCABEZADO;

        private Constructor(String colorDePestana) {
            this.colorDePestana = colorDePestana;
        }

        public Constructor titulo(String texto, String subtitulo) {
            titulo = Optional.of(new Titulo(texto, subtitulo));
            return this;
        }

        public Constructor ancho(String encabezado, int caracteres) {
            anchos.put(encabezado, caracteres);
            return this;
        }

        /** Los anchos de todas las columnas, en el orden de los encabezados. */
        public Constructor anchos(List<String> encabezados, int... caracteres) {
            if (encabezados.size() != caracteres.length) {
                throw new IllegalArgumentException("Hace falta un ancho por encabezado");
            }
            for (int n = 0; n < caracteres.length; n++) {
                ancho(encabezados.get(n), caracteres[n]);
            }
            return this;
        }

        public Constructor columnasFijas(int cuantas) {
            columnasFijas = cuantas;
            return this;
        }

        public Constructor conFiltro() {
            filtro = true;
            return this;
        }

        public Constructor conCebra() {
            cebra = true;
            return this;
        }

        /** Para leer, no para filtrar: sin cuadrícula y con una línea fina bajo cada fila. */
        public Constructor conLineasEnLugarDeCuadricula() {
            cuadricula = false;
            lineas = true;
            return this;
        }

        public Constructor enVertical() {
            vertical = true;
            return this;
        }

        public Constructor altoDelEncabezado(int puntos) {
            altoEncabezado = puntos;
            return this;
        }

        public Constructor total(int fila) {
            filasDeTotal.add(fila);
            return this;
        }

        public Constructor totalALaIzquierda() {
            totalALaIzquierda = true;
            return this;
        }

        public Constructor tinte(int fila, Tinte tinte) {
            tintesDeFila.put(fila, tinte);
            return this;
        }

        public Constructor tinte(int fila, int columna, Tinte tinte) {
            tintesDeCelda.put(new Celda(fila, columna), tinte);
            return this;
        }

        public Constructor marca(int fila, Tono tono) {
            marcas.put(fila, tono);
            return this;
        }

        public Constructor centradas(String... encabezados) {
            centradas.addAll(Arrays.asList(encabezados));
            return this;
        }

        public Constructor conAjuste(String... encabezados) {
            conAjuste.addAll(Arrays.asList(encabezados));
            return this;
        }

        public Constructor enNegrita(String... encabezados) {
            enNegrita.addAll(Arrays.asList(encabezados));
            return this;
        }

        public Diseno listo() {
            return new Diseno(
                    titulo,
                    anchos,
                    columnasFijas,
                    filtro,
                    cebra,
                    cuadricula,
                    lineas,
                    vertical,
                    altoEncabezado,
                    colorDePestana,
                    filasDeTotal,
                    tintesDeFila,
                    tintesDeCelda,
                    centradas,
                    conAjuste,
                    enNegrita,
                    marcas,
                    totalALaIzquierda);
        }
    }
}
