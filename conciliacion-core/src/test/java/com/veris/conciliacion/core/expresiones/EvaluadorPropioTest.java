package com.veris.conciliacion.core.expresiones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Evaluador de expresiones propio (TSK-014; DEC-009, DEC-061)")
class EvaluadorPropioTest {

    private static final Map<String, TipoValor> CAMPOS = Map.of(
            "valor_total", TipoValor.NUMERO,
            "comision", TipoValor.NUMERO,
            "valor_pago", TipoValor.NUMERO,
            "tipo_registro", TipoValor.TEXTO,
            "numero_liquidacion", TipoValor.TEXTO,
            "perfil", TipoValor.TEXTO,
            "fecha_vale", TipoValor.FECHA,
            "lote", TipoValor.NUMERO);

    private final EvaluadorPropio evaluador = new EvaluadorPropio();

    /** Un registro de prueba: sus campos, los parámetros y los feriados. */
    private record Registro(Map<String, Valor> campos, Map<String, Valor> parametros, Set<LocalDate> feriados)
            implements Contexto {

        static Registro con(Object... pares) {
            Map<String, Valor> campos = new HashMap<>();
            for (int i = 0; i < pares.length; i += 2) {
                campos.put((String) pares[i], (Valor) pares[i + 1]);
            }
            return new Registro(campos, Map.of(), Set.of());
        }

        Registro conParametro(String clave, Valor valor) {
            Map<String, Valor> nuevos = new HashMap<>(parametros);
            nuevos.put(clave, valor);
            return new Registro(campos, nuevos, feriados);
        }

        Registro conFeriado(LocalDate fecha) {
            return new Registro(campos, parametros, Set.of(fecha));
        }

        @Override
        public Valor campo(String nombre) {
            return campos.getOrDefault(nombre, Valor.Nulo.VALOR);
        }

        @Override
        public Valor parametro(String clave) {
            Valor valor = parametros.get(clave);
            if (valor == null) {
                throw new EvaluacionFallida("No existe el parámetro " + clave);
            }
            return valor;
        }

        @Override
        public boolean esDiaHabil(LocalDate fecha) {
            DayOfWeek dia = fecha.getDayOfWeek();
            return dia != DayOfWeek.SATURDAY && dia != DayOfWeek.SUNDAY && !feriados.contains(fecha);
        }
    }

    private static Valor cifra(String texto) {
        return Valor.numero(new BigDecimal(texto));
    }

    private boolean cumple(String expresion, Contexto contexto) {
        return evaluador.compilar(expresion, CAMPOS).cumple(contexto);
    }

    private Valor evaluar(String expresion, Contexto contexto) {
        return evaluador.compilar(expresion, CAMPOS).evaluar(contexto);
    }

    @Nested
    @DisplayName("Aritmética exacta con BigDecimal")
    class Aritmetica {

        @Test
        @DisplayName("DIN-14 total del vale = comisión + valor a pagar, exacto al centavo")
        void totalDelVale() {
            Registro vale = Registro.con(
                    "valor_total", cifra("100.00"), "comision", cifra("3.00"), "valor_pago", cifra("97.00"));
            assertThat(cumple("valor_total == comision + valor_pago", vale)).isTrue();
            Registro descuadrado = Registro.con(
                    "valor_total", cifra("100.00"), "comision", cifra("3.00"), "valor_pago", cifra("96.99"));
            assertThat(cumple("valor_total == comision + valor_pago", descuadrado))
                    .isFalse();
        }

        @Test
        @DisplayName("Sin error de coma flotante: 0.1 + 0.2 es exactamente 0.3")
        void sinComaFlotante() {
            assertThat(cumple("0.1 + 0.2 == 0.3", Registro.con())).isTrue();
        }

        @Test
        @DisplayName("Las cifras se comparan por su valor, no por su escala: 1.0 == 1.00")
        void compareTo() {
            assertThat(cumple("1.0 == 1.00", Registro.con())).isTrue();
            assertThat(cumple("1.0 != 1.00", Registro.con())).isFalse();
        }

        @Test
        @DisplayName("Multiplicación, resta y signo, sin redondeo")
        void operaciones() {
            assertThat(evaluar("2.50 * 3", Registro.con())).isEqualTo(cifra("7.50"));
            assertThat(cumple("-5 + 10 == 5", Registro.con())).isTrue();
            assertThat(cumple("10 - 2 * 3 == 4", Registro.con())).isTrue();
            assertThat(cumple("(10 - 2) * 3 == 24", Registro.con())).isTrue();
            assertThat(evaluar("-comision", Registro.con("comision", cifra("3.25"))))
                    .isEqualTo(cifra("-3.25"));
        }

        @Test
        @DisplayName("Una operación con un campo vacío falla: el registro no se calcula a medias")
        void campoVacio() {
            assertThatThrownBy(() -> evaluar("comision + valor_pago", Registro.con("comision", cifra("1.00"))))
                    .isInstanceOf(EvaluacionFallida.class)
                    .hasMessageContaining("campo vacío");
        }
    }

    @Nested
    @DisplayName("Comparaciones, texto y nulos")
    class Comparaciones {

        @Test
        @DisplayName("Texto con comillas simples y comillas dobladas dentro")
        void texto() {
            assertThat(cumple("tipo_registro == '1'", Registro.con("tipo_registro", Valor.texto("1"))))
                    .isTrue();
            assertThat(cumple("perfil == 'O''Brien'", Registro.con("perfil", Valor.texto("O'Brien"))))
                    .isTrue();
        }

        @Test
        @DisplayName("Orden de cifras y de fechas")
        void orden() {
            Registro vale =
                    Registro.con("valor_total", cifra("10"), "fecha_vale", Valor.fecha(LocalDate.of(2026, 11, 3)));
            assertThat(cumple("valor_total > 9.99", vale)).isTrue();
            assertThat(cumple("valor_total <= 10.00", vale)).isTrue();
            assertThat(cumple("valor_total < 10", vale)).isFalse();
            assertThat(cumple("valor_total >= 10.01", vale)).isFalse();
            assertThat(cumple("fecha_vale > fecha_vale", vale)).isFalse();
        }

        @Test
        @DisplayName("DEC-061 p. 4 Comparar con un campo vacío da falso, salvo con el literal null")
        void nulos() {
            Registro vacio = Registro.con();
            assertThat(cumple("perfil == 'x'", vacio)).isFalse();
            assertThat(cumple("perfil != 'x'", vacio)).isFalse();
            assertThat(cumple("perfil == null", vacio)).isTrue();
            assertThat(cumple("perfil != null", vacio)).isFalse();
            assertThat(cumple("null == perfil", Registro.con("perfil", Valor.texto("a"))))
                    .isFalse();
            assertThat(cumple("valor_total > 1", vacio)).isFalse();
        }

        @Test
        @DisplayName("Una condición que da nulo no se cumple")
        void condicionNula() {
            assertThat(cumple("not (perfil == null and perfil == null) or null == null", Registro.con()))
                    .isTrue();
            assertThat(evaluador.compilar("perfil", CAMPOS).cumple(Registro.con()))
                    .isFalse();
        }
    }

    @Nested
    @DisplayName("Lógica y pertenencia")
    class Logica {

        @Test
        @DisplayName("and, or y not, con cortocircuito: el lado que no hace falta no se evalúa")
        void cortocircuito() {
            Registro vale = Registro.con("comision", cifra("1"));
            assertThat(cumple("false and comision + valor_pago == 1", vale)).isFalse();
            assertThat(cumple("true or comision + valor_pago == 1", vale)).isTrue();
            assertThat(cumple("not false", vale)).isTrue();
            assertThat(cumple("not (comision == 1)", vale)).isFalse();
        }

        @Test
        @DisplayName("Precedencia: and antes que or")
        void precedencia() {
            assertThat(cumple("true or false and false", Registro.con())).isTrue();
            assertThat(cumple("(true or false) and false", Registro.con())).isFalse();
        }

        @Test
        @DisplayName("in con una lista fija y con un parámetro (la exclusión de perfiles del pack común)")
        void pertenencia() {
            Registro partida = Registro.con("perfil", Valor.texto("clientes generales"))
                    .conParametro("perfiles_excluidos", Valor.lista(List.of(Valor.texto("clientes generales"))));
            assertThat(cumple("perfil in parametro('perfiles_excluidos')", partida))
                    .isTrue();
            assertThat(cumple("perfil in ['otro', 'distinto']", partida)).isFalse();
            assertThat(cumple("valor_total in [1, 2.00]", Registro.con("valor_total", cifra("2"))))
                    .isTrue();
            assertThat(cumple("perfil in ['a']", Registro.con())).isFalse();
        }

        @Test
        @DisplayName("in con un parámetro que no es una lista falla al evaluar")
        void parametroNoLista() {
            Registro partida = Registro.con("perfil", Valor.texto("a")).conParametro("x", Valor.texto("a"));
            assertThatThrownBy(() -> cumple("perfil in parametro('x')", partida))
                    .isInstanceOf(EvaluacionFallida.class);
        }
    }

    @Nested
    @DisplayName("Funciones de la lista cerrada")
    class Funciones {

        @ParameterizedTest(name = "ultimos_digitos de «{0}» → «{1}»")
        @CsvSource({"12345678,45678", "1234,1234", "00096094,96094"})
        @DisplayName("DIN-11 ultimos_digitos(numero_liquidacion, 5)")
        void ultimosDigitos(String numero, String esperado) {
            assertThat(evaluar(
                            "ultimos_digitos(numero_liquidacion, 5)",
                            Registro.con("numero_liquidacion", Valor.texto(numero))))
                    .isEqualTo(Valor.texto(esperado));
        }

        @Test
        @DisplayName("ultimos_digitos de una cifra, y de un campo vacío")
        void ultimosDigitosDeCifra() {
            assertThat(evaluar("ultimos_digitos(lote, 3)", Registro.con("lote", cifra("4501"))))
                    .isEqualTo(Valor.texto("501"));
            assertThat(evaluar("ultimos_digitos(lote, 3)", Registro.con())).isEqualTo(Valor.Nulo.VALOR);
        }

        @Test
        @DisplayName("ultimo_dia_habil_mes salta el fin de semana y los feriados")
        void ultimoDiaHabil() {
            // 31-oct-2026 es sábado: el último hábil es el viernes 30
            Registro vale = Registro.con("fecha_vale", Valor.fecha(LocalDate.of(2026, 10, 5)));
            assertThat(evaluar("ultimo_dia_habil_mes(fecha_vale)", vale))
                    .isEqualTo(Valor.fecha(LocalDate.of(2026, 10, 30)));
            assertThat(evaluar("ultimo_dia_habil_mes(fecha_vale)", vale.conFeriado(LocalDate.of(2026, 10, 30))))
                    .isEqualTo(Valor.fecha(LocalDate.of(2026, 10, 29)));
        }

        @Test
        @DisplayName("siguiente_dia_habil es el primer día hábil después de la fecha")
        void siguienteDiaHabil() {
            // viernes 27-nov-2026 → lunes 30-nov-2026
            Registro vale = Registro.con("fecha_vale", Valor.fecha(LocalDate.of(2026, 11, 27)));
            assertThat(evaluar("siguiente_dia_habil(fecha_vale)", vale))
                    .isEqualTo(Valor.fecha(LocalDate.of(2026, 11, 30)));
            assertThat(evaluar("siguiente_dia_habil(fecha_vale)", Registro.con()))
                    .isEqualTo(Valor.Nulo.VALOR);
        }

        @Test
        @DisplayName("Un calendario sin días hábiles falla en lugar de dar un día cualquiera")
        void calendarioSinHabiles() {
            Contexto sinHabiles = new Contexto() {
                @Override
                public Valor campo(String nombre) {
                    return Valor.fecha(LocalDate.of(2026, 10, 5));
                }

                @Override
                public Valor parametro(String clave) {
                    throw new EvaluacionFallida("sin parámetros");
                }

                @Override
                public boolean esDiaHabil(LocalDate fecha) {
                    return false;
                }
            };
            assertThatThrownBy(() -> evaluar("ultimo_dia_habil_mes(fecha_vale)", sinHabiles))
                    .isInstanceOf(EvaluacionFallida.class);
        }

        @Test
        @DisplayName("DEC-061 p. 3 suma compila, pero todavía no se evalúa")
        void suma() {
            Expresion expresion = evaluador.compilar("suma(valor_pago) == valor_total", CAMPOS);
            assertThat(expresion.tipo()).isEqualTo(TipoValor.BOOLEANO);
            assertThatThrownBy(() -> expresion.evaluar(Registro.con()))
                    .isInstanceOf(EvaluacionFallida.class)
                    .hasMessageContaining("DEC-061");
        }

        @Test
        @DisplayName("Un parámetro que no existe falla al evaluar")
        void parametroInexistente() {
            assertThatThrownBy(
                            () -> cumple("perfil in parametro('no_existe')", Registro.con("perfil", Valor.texto("a"))))
                    .isInstanceOf(EvaluacionFallida.class);
        }
    }

    @Nested
    @DisplayName("Lo que no compila")
    class NoCompila {

        @ParameterizedTest(name = "«{0}»")
        @ValueSource(
                strings = {
                    "inventado == '1'",
                    "dia_semana(fecha_vale) == 1",
                    "tipo_registro + 1",
                    "tipo_registro == 1",
                    "perfil < 'b'",
                    "perfil in perfil",
                    "valor_total == 1 == 1",
                    "(valor_total == 1",
                    "perfil == 'sin cerrar",
                    "valor_total / 2",
                    "perfil.length() == 3",
                    "tipo_registro = '1'",
                    "valor_total == 1;",
                    "Perfil == 'a'",
                    "ultimos_digitos(numero_liquidacion, comision)",
                    "ultimos_digitos(numero_liquidacion, 0)",
                    "ultimos_digitos(numero_liquidacion)",
                    "parametro(perfil)",
                    "perfil in [perfil]",
                    "not valor_total",
                    "valor_total and true",
                    "suma()",
                    "ultimo_dia_habil_mes(perfil)",
                    "",
                    "   ",
                    "and",
                    "valor_total ==",
                    "[1, 2",
                    "null < 1"
                })
        void noCompila(String expresion) {
            assertThatThrownBy(() -> evaluador.compilar(expresion, CAMPOS)).isInstanceOf(ExpresionNoValida.class);
        }

        @Test
        @DisplayName("El error dice la posición")
        void posicion() {
            assertThatThrownBy(() -> evaluador.compilar("tipo_registro == inventado", CAMPOS))
                    .isInstanceOfSatisfying(
                            ExpresionNoValida.class,
                            e -> assertThat(e.posicion()).isEqualTo(17))
                    .hasMessageContaining("'inventado' no es un campo canónico")
                    .hasMessageContaining("posición 18");
        }

        @Test
        @DisplayName("Una expresión más larga que el límite no se compila")
        void demasiadoLarga() {
            String larga = "valor_total == 1" + " or valor_total == 1".repeat(EvaluadorPropio.LONGITUD_MAXIMA / 10);
            assertThatThrownBy(() -> evaluador.compilar(larga, CAMPOS)).hasMessageContaining("caracteres");
        }

        @Test
        @DisplayName("Una expresión que anida demasiado no se compila")
        void demasiadoAnidada() {
            String anidada = "(".repeat(Sintactico.PROFUNDIDAD_MAXIMA + 1) + "true"
                    + ")".repeat(Sintactico.PROFUNDIDAD_MAXIMA + 1);
            assertThatThrownBy(() -> evaluador.compilar(anidada, CAMPOS)).hasMessageContaining("niveles");
        }

        @Test
        @DisplayName("Una expresión compilada recuerda su texto y su tipo")
        void textoYTipo() {
            Expresion expresion = evaluador.compilar("ultimos_digitos(numero_liquidacion, 5)", CAMPOS);
            assertThat(expresion).hasToString("ultimos_digitos(numero_liquidacion, 5)");
            assertThat(expresion.tipo()).isEqualTo(TipoValor.TEXTO);
            assertThat(evaluador.compilar("parametro('x')", CAMPOS).tipo()).isEqualTo(TipoValor.DESCONOCIDO);
        }
    }
}
