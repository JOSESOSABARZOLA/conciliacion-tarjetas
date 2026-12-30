package com.veris.conciliacion.core.pack;

import static com.veris.conciliacion.core.pack.PacksDePrueba.BANCO;
import static com.veris.conciliacion.core.pack.PacksDePrueba.cambiar;
import static com.veris.conciliacion.core.pack.PacksDePrueba.comunBase;
import static com.veris.conciliacion.core.pack.PacksDePrueba.con;
import static com.veris.conciliacion.core.pack.PacksDePrueba.enCarpeta;
import static com.veris.conciliacion.core.pack.PacksDePrueba.liquidadorBase;
import static com.veris.conciliacion.core.pack.PacksDePrueba.sin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Carga y validación de los packs (TSK-015)")
class BankPackLoaderTest {

    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final String MATCHING = "matching.yaml";
    private static final String BANK = "bank.yaml";
    private static final String CALCULOS = "calculos.yaml";
    private static final String LAYOUT = "layouts/liquidacion.yaml";

    private static BankPackLoader cargador;

    @BeforeAll
    static void crearCargador() {
        cargador = new BankPackLoader(PacksDePrueba.esquemas());
    }

    private static PackLoadReport cargar(ContenidoPack liquidador) {
        return cargador.cargar(comunBase(), List.of(liquidador), COMMIT);
    }

    /** Los errores de un pack deshabilitado; falla si el pack quedó habilitado. */
    private static List<PackValidationError> errores(PackLoadReport reporte, String carpeta) {
        assertThat(reporte.habilitados()).doesNotContainKey(carpeta);
        assertThat(reporte.deshabilitados()).containsKey(carpeta);
        return reporte.deshabilitados().get(carpeta);
    }

    private static List<String> reglas(List<PackValidationError> hallazgos) {
        return hallazgos.stream().map(PackValidationError::reglaId).toList();
    }

    @Test
    @DisplayName("V1 a V12 Un pack válido queda habilitado con su versión, su commit y su huella")
    void packValido() {
        PackLoadReport reporte = cargar(liquidadorBase());

        assertThat(reporte.deshabilitados()).isEmpty();
        assertThat(reporte.comun()).isPresent();
        assertThat(reporte.comun().get().ref().bancoId()).isNull();
        assertThat(reporte.comun().get().ambito()).isEqualTo(AmbitoPack.COMUN);
        BankPack pack = reporte.habilitados().get(BANCO);
        assertThat(pack.ref().bancoId()).isEqualTo(BANCO);
        assertThat(pack.ref().packVersion()).isEqualTo("1.0.0");
        assertThat(pack.ref().gitCommit()).isEqualTo(COMMIT);
        assertThat(pack.ref().schemaVersion()).isEqualTo(1);
        assertThat(pack.ref().packHash()).matches("[0-9a-f]{64}");
        assertThat(pack.modo()).isEqualTo(ModoPack.BORRADOR);
        assertThat(pack.config()).startsWith("{\"ambito\":\"LIQUIDADOR\",\"archivos\":{");
    }

    @Nested
    @DisplayName("V1 Cada archivo se lee y cumple su esquema")
    class V1 {

        @Test
        @DisplayName("V1 Un YAML mal escrito deshabilita su pack")
        void yamlMalEscrito() {
            List<PackValidationError> errores =
                    errores(cargar(con(liquidadorBase(), BANK, "banco: [sin cerrar")), BANCO);
            assertThat(errores).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.archivo()).isEqualTo("banks/banco-prueba/bank.yaml");
                assertThat(e.mensaje()).startsWith("No se puede leer como YAML");
            });
        }

        @Test
        @DisplayName("V1 Una clave repetida deshabilita el pack")
        void claveRepetida() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(),
                    BANK,
                    "pack_version: \"1.0.0\"",
                    "pack_version: \"1.0.0\"\npack_version: \"1.0.1\"");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).contains("pack_version"));
        }

        @Test
        @DisplayName("V1 Una clave que el esquema no conoce deshabilita el pack")
        void claveDesconocida() {
            ContenidoPack pack =
                    cambiar(liquidadorBase(), BANK, "  modo: borrador", "  modo: borrador\n  habilitado: true");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.jsonPointer()).isEqualTo("/banco");
                assertThat(e.mensaje()).contains("habilitado");
            });
        }

        @Test
        @DisplayName("V1 Una tasa escrita como número, y no como texto, se rechaza")
        void tasaComoNumero() {
            ContenidoPack pack = cambiar(liquidadorBase(), CALCULOS, "tasa: \"10.00\"", "tasa: 10.00");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.jsonPointer()).isEqualTo("/calculos/impuestos/iva/0/tasa");
            });
        }

        @Test
        @DisplayName("V1 Falta un archivo obligatorio")
        void faltaArchivo() {
            assertThat(errores(cargar(sin(liquidadorBase(), MATCHING)), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.archivo()).isEqualTo("banks/banco-prueba/matching.yaml");
                assertThat(e.mensaje()).isEqualTo("Falta el archivo");
            });
        }

        @Test
        @DisplayName("V1 Un pack sin layouts no se habilita")
        void sinLayouts() {
            assertThat(errores(cargar(sin(liquidadorBase(), LAYOUT)), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).isEqualTo("El pack no tiene ningún layout"));
        }

        @Test
        @DisplayName("V1 Un archivo que no es de ningún tipo de pack lo deshabilita")
        void archivoAjeno() {
            assertThat(errores(cargar(con(liquidadorBase(), "notas.yaml", "nota: algo")), BANCO))
                    .anySatisfy(e -> assertThat(e.archivo()).isEqualTo("banks/banco-prueba/notas.yaml"));
        }

        @Test
        @DisplayName("V1 Dos layouts con el mismo id")
        void layoutRepetido() {
            ContenidoPack pack = con(
                    liquidadorBase(),
                    "layouts/otra.yaml",
                    liquidadorBase().archivos().get(LAYOUT));
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).contains("tiene que ser único en el pack"));
        }
    }

    @Test
    @DisplayName("V2 banco.id distinto del nombre de la carpeta")
    void idDistintoDeLaCarpeta() {
        List<PackValidationError> errores =
                errores(cargar(enCarpeta(liquidadorBase(), "otra-carpeta")), "otra-carpeta");
        assertThat(errores).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V2");
            assertThat(e.jsonPointer()).isEqualTo("/banco/id");
        });
    }

    @Test
    @DisplayName("V2 Una versión de esquema que el motor no admite")
    void versionNoAdmitida() {
        ContenidoPack pack = cambiar(liquidadorBase(), BANK, "schema_version: 1", "schema_version: 2");
        assertThat(reglas(errores(cargar(pack), BANCO))).contains("V2");
    }

    @Test
    @DisplayName("V3 Una llave de cruce que no es un campo canónico")
    void llaveNoCanonica() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                MATCHING,
                "llaves: [lote, voucher, autorizacion]",
                "llaves: [lote, voucher, inventado]");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V3");
            assertThat(e.jsonPointer()).isEqualTo("/matching/niveles/0/llaves/2");
        });
    }

    @Test
    @DisplayName("V3 Un margen de fecha sin la fecha del vale entre los campos canónicos (AP-402)")
    void margenSinFechaDelVale() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                MATCHING,
                "llaves: [lote, voucher, autorizacion]",
                "llaves: [lote, voucher, autorizacion], tolerancias: { fecha_dias: 0 }");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V3");
            assertThat(e.jsonPointer()).isEqualTo("/matching/niveles/0/tolerancias/fecha_dias");
        });
    }

    private static ContenidoPack comunConFechaDelVale() {
        return cambiar(
                comunBase(),
                "campos-canonicos.yaml",
                "valor_pago:     { tipo: decimal }",
                "valor_pago:     { tipo: decimal }\n  fecha_vale:     { tipo: fecha }");
    }

    @Test
    @DisplayName("V3 Una columna que se usa no puede ser opcional: solo una ignorada puede faltar (AP-412)")
    void opcionalQueSeUsa() {
        ContenidoPack pack =
                cambiar(liquidadorBase(), LAYOUT, "destino: valor_total", "destino: valor_total, opcional: true");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V3");
            assertThat(e.jsonPointer()).isEqualTo("/campos/4/opcional");
        });
    }

    @Test
    @DisplayName("V3 Un destino de layout que no es un campo canónico")
    void destinoNoCanonico() {
        ContenidoPack pack = cambiar(liquidadorBase(), LAYOUT, "destino: valor_total", "destino: valor_inventado");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V3");
            assertThat(e.jsonPointer()).isEqualTo("/campos/4/destino");
        });
    }

    @Test
    @DisplayName("V3 La marca por archivo tiene que ser una marca canónica y una de las del liquidador (AP-188 a)")
    void marcaPorArchivo() {
        String archivo = "archivo: { formato: csv, encoding: utf-8, delimitador: \";\", tiene_cabecera: true }";
        ContenidoPack valida = cambiar(liquidadorBase(), LAYOUT, archivo, conMarca("VISA"));
        // MASTERCARD es canónica, pero el liquidador de prueba solo declara VISA
        ContenidoPack ajena = cambiar(
                cambiar(liquidadorBase(), BANK, "marcas: [VISA, MASTERCARD]", "marcas: [VISA]"),
                LAYOUT,
                archivo,
                conMarca("MASTERCARD"));
        ContenidoPack inventada = cambiar(liquidadorBase(), LAYOUT, archivo, conMarca("INVENTADA"));

        assertThat(cargar(valida).habilitados()).containsKey(BANCO);
        assertThat(errores(cargar(ajena), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V3");
            assertThat(e.jsonPointer()).isEqualTo("/archivo/marca_por_archivo/0/marca");
            assertThat(e.mensaje()).contains("banco.marcas");
        });
        assertThat(errores(cargar(inventada), BANCO))
                .anySatisfy(e -> assertThat(e.mensaje()).contains("campo canónico marca"));
    }

    @Test
    @DisplayName("V3 El cuadre por bloque usa campos canónicos (AP-188 b)")
    void cuadrePorBloque() {
        String filtros = "filtros_exclusion:";
        String cuadre = "cuadre_por_bloque: { campo_tipo: tipo_registro, tipo_inicio: \"1\", tipo_detalle: \"2\","
                + " tipo_total: \"3\", importes: [valor_total, valor_inventado] }\nfiltros_exclusion:";

        assertThat(errores(cargar(cambiar(liquidadorBase(), LAYOUT, filtros, cuadre)), BANCO))
                .anySatisfy(e -> {
                    assertThat(e.reglaId()).isEqualTo("V3");
                    assertThat(e.jsonPointer()).isEqualTo("/cuadre_por_bloque/importes/1");
                });
    }

    @ParameterizedTest(name = "AP-285 V3 La fecha de pago del cuadre tiene que ser un campo fecha del layout: {0}")
    @ValueSource(strings = {"lote", "fecha_vale"})
    void fechaDePagoDelCuadre(String campo) {
        String filtros = "filtros_exclusion:";
        String cuadre = "cuadre_por_bloque: { campo_tipo: tipo_registro, tipo_inicio: \"1\", tipo_detalle: \"2\","
                + " tipo_total: \"3\", importes: [valor_total], campo_fecha_pago: " + campo + " }\nfiltros_exclusion:";

        assertThat(errores(cargar(cambiar(liquidadorBase(), LAYOUT, filtros, cuadre)), BANCO))
                .anySatisfy(e -> {
                    assertThat(e.reglaId()).isEqualTo("V3");
                    assertThat(e.jsonPointer()).isEqualTo("/cuadre_por_bloque/campo_fecha_pago");
                });
    }

    private static String conMarca(String marca) {
        return "archivo: { formato: csv, encoding: utf-8, delimitador: \";\", tiene_cabecera: true,"
                + " marca_por_archivo: [{ patron_nombre: \"ARCHIVO-*.CSV\", marca: " + marca + " }] }";
    }

    @Test
    @DisplayName("V4 Una columna de plantilla con un campo que no existe")
    void columnaDesconocida() {
        ContenidoPack pack =
                cambiar(liquidadorBase(), "contabilizacion.yaml", "fuente: lote", "fuente: campo_inexistente");
        assertThat(reglas(errores(cargar(pack), BANCO))).contains("V4");
    }

    @Test
    @DisplayName("V4 Una fuente provisional de plantilla que no es un campo canónico (AP-192)")
    void fuenteProvisionalDesconocida() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                "contabilizacion.yaml",
                "fuente: lote",
                "fuente: POR_CONFIRMAR, fuente_provisional: campo_inexistente");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(error -> {
            assertThat(error.reglaId()).isEqualTo("V4");
            assertThat(error.jsonPointer()).isEqualTo("/contabilizacion/plantillas/0/columnas/0/fuente_provisional");
        });
    }

    @Test
    @DisplayName("V6 Una fuente provisional de plantilla avisa en borrador y la plantilla la usa (AP-192)")
    void fuenteProvisionalEnBorrador() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                "contabilizacion.yaml",
                "fuente: lote",
                "fuente: POR_CONFIRMAR, fuente_provisional: lote");

        PackLoadReport reporte = cargar(pack);

        assertThat(reporte.advertencias()).anySatisfy(aviso -> {
            assertThat(aviso.reglaId()).isEqualTo("V6");
            assertThat(aviso.jsonPointer()).isEqualTo("/contabilizacion/plantillas/0/columnas/0/fuente_provisional");
        });
        BankPack banco = reporte.habilitados().get(BANCO);
        assertThat(banco.plantillasContables()).singleElement().satisfies(plantilla -> {
            assertThat(plantilla.columnas().getFirst().fuente()).contains("lote");
            assertThat(plantilla.columnas().get(1).fuente()).contains("'PAGO'");
        });
        assertThat(banco.formatoCsv()).hasValueSatisfying(formato -> {
            assertThat(formato.delimitador()).isEqualTo("|");
            assertThat(formato.decimal()).isEqualTo(".");
            assertThat(formato.cabecera())
                    .as("sin cabecera en el pack, el archivo no la lleva")
                    .isFalse();
        });
    }

    @Test
    @DisplayName("El asiento de cobro del pack lleva la fecha del vale en sus textos; sin él, o con algo por confirmar,"
            + " el pack no lo da (AP-494)")
    void asientoDeCobro() {
        String linea = "{ tipo_cuenta: \"T\", cuenta: \"C-1\", departamento: \"D\" }";
        String asiento =
                "  asiento_cobro:\n    texto: \"COBRO AL {fecha}\"\n    texto_error: \"COBRO AL {fecha} Err\"\n"
                        + "    tipo_contrapartida: \"T\"\n    lineas:\n      banco: " + linea + "\n"
                        + "      comision: { tipo_cuenta: \"T\", cuenta: \"C-2\", departamento: \"D\", columna_j: \"0000\" }\n"
                        + "      conciliados: " + linea + "\n      sin_conciliar: " + linea + "\n      sin_importe: "
                        + linea
                        + "\n  detalle_persistente: true";

        assertThat(cargar(liquidadorBase()).habilitados().get(BANCO).asientoDeCobro())
                .isEmpty();
        ContenidoPack completo =
                cambiar(liquidadorBase(), "contabilizacion.yaml", "  detalle_persistente: true", asiento);
        assertThat(cargar(completo).habilitados().get(BANCO).asientoDeCobro()).hasValueSatisfying(dado -> {
            assertThat(dado.textoAl(LocalDate.of(2026, 11, 3))).isEqualTo("COBRO AL 03-11-2026");
            assertThat(dado.textoDeErrorAl(LocalDate.of(2026, 11, 3))).isEqualTo("COBRO AL 03-11-2026 Err");
            assertThat(dado.comision().cuenta()).isEqualTo("C-2");
            assertThat(dado.comision().columnaJ()).contains("0000");
            assertThat(dado.banco().columnaJ()).isEmpty();
        });
        ContenidoPack porConfirmar = cambiar(
                liquidadorBase(),
                "contabilizacion.yaml",
                "  detalle_persistente: true",
                asiento.replace("\"C-2\"", "POR_CONFIRMAR"));
        assertThat(cargar(porConfirmar).habilitados().get(BANCO).asientoDeCobro())
                .isEmpty();
    }

    @Test
    @DisplayName("V6 En producción, una fuente provisional de plantilla deshabilita el pack (AP-192)")
    void fuenteProvisionalEnProduccion() {
        ContenidoPack pack = cambiar(
                cambiar(
                        liquidadorBase(),
                        "contabilizacion.yaml",
                        "fuente: lote",
                        "fuente: POR_CONFIRMAR, fuente_provisional: lote"),
                BANK,
                "modo: borrador",
                "modo: produccion");
        assertThat(errores(cargar(pack), BANCO))
                .anySatisfy(error -> assertThat(error.jsonPointer()).endsWith("/fuente_provisional"));
    }

    @Nested
    @DisplayName("V5 Las vigencias no se solapan ni dejan huecos")
    class V5 {

        private static final String VIGENCIA =
                "- { effective_from: \"2026-01-01\", effective_to: null, modo: tasa, tasa: \"10.00\" }";

        private ContenidoPack conVigencias(String primera, String segunda) {
            return cambiar(liquidadorBase(), CALCULOS, VIGENCIA, primera + "\n      " + segunda);
        }

        @Test
        @DisplayName("V5 Dos vigencias contiguas son válidas")
        void contiguas() {
            ContenidoPack pack = conVigencias(
                    "- { effective_from: \"2026-01-01\", effective_to: \"2026-07-01\", modo: tasa, tasa: \"10.00\" }",
                    "- { effective_from: \"2026-07-01\", effective_to: null, modo: tasa, tasa: \"11.00\" }");
            assertThat(cargar(pack).habilitados()).containsKey(BANCO);
        }

        @Test
        @DisplayName("V5 Dos vigencias que se solapan")
        void solape() {
            ContenidoPack pack = conVigencias(
                    "- { effective_from: \"2026-01-01\", effective_to: \"2026-08-01\", modo: tasa, tasa: \"10.00\" }",
                    "- { effective_from: \"2026-07-01\", effective_to: null, modo: tasa, tasa: \"11.00\" }");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V5");
                assertThat(e.mensaje()).startsWith("Solape");
            });
        }

        @Test
        @DisplayName("V5 Un hueco entre dos vigencias")
        void hueco() {
            ContenidoPack pack = conVigencias(
                    "- { effective_from: \"2026-01-01\", effective_to: \"2026-06-01\", modo: tasa, tasa: \"10.00\" }",
                    "- { effective_from: \"2026-07-01\", effective_to: null, modo: tasa, tasa: \"11.00\" }");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).startsWith("Hueco"));
        }

        @Test
        @DisplayName("V5 Una vigencia abierta que no es la última")
        void abiertaQueNoEsLaUltima() {
            ContenidoPack pack = conVigencias(
                    "- { effective_from: \"2026-01-01\", effective_to: null, modo: tasa, tasa: \"10.00\" }",
                    "- { effective_from: \"2026-07-01\", effective_to: null, modo: tasa, tasa: \"11.00\" }");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).startsWith("Solo la última vigencia"));
        }

        @Test
        @DisplayName("V5 Una vigencia que termina antes de empezar")
        void alReves() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(),
                    CALCULOS,
                    VIGENCIA,
                    "- { effective_from: \"2026-07-01\", effective_to: \"2026-01-01\", modo: tasa, tasa: \"10.00\" }");
            assertThat(reglas(errores(cargar(pack), BANCO))).contains("V5");
        }

        @Test
        @DisplayName("V5 Con una fecha por confirmar no se comprueban: queda el aviso de V6")
        void fechaPorConfirmar() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(),
                    CALCULOS,
                    "effective_from: \"2026-01-01\", effective_to: null, modo: tasa",
                    "effective_from: POR_CONFIRMAR, effective_to: null, modo: tasa");
            PackLoadReport reporte = cargar(pack);
            assertThat(reporte.habilitados()).containsKey(BANCO);
            assertThat(reporte.advertencias()).anySatisfy(a -> {
                assertThat(a.reglaId()).isEqualTo("V6");
                assertThat(a.jsonPointer()).isEqualTo("/calculos/impuestos/iva/0/effective_from");
            });
        }
    }

    @Nested
    @DisplayName("V6 Lo que queda por confirmar")
    class V6 {

        private ContenidoPack origenDeLlavePorConfirmar(ContenidoPack pack) {
            return cambiar(pack, LAYOUT, "origen: LOTE,", "origen: POR_CONFIRMAR,");
        }

        private ContenidoPack enProduccion(ContenidoPack pack) {
            return cambiar(pack, BANK, "modo: borrador", "modo: produccion");
        }

        @Test
        @DisplayName("V6 En borrador, el origen de una llave por confirmar es un aviso")
        void avisoEnBorrador() {
            PackLoadReport reporte = cargar(origenDeLlavePorConfirmar(liquidadorBase()));
            assertThat(reporte.habilitados()).containsKey(BANCO);
            assertThat(reporte.advertencias()).anySatisfy(a -> {
                assertThat(a.reglaId()).isEqualTo("V6");
                assertThat(a.bloqueante()).isFalse();
                assertThat(a.jsonPointer()).isEqualTo("/campos/1/origen");
                assertThat(a.mensaje()).contains("campo crítico");
            });
        }

        @Test
        @DisplayName("V6 En producción, el origen de una llave por confirmar deshabilita el pack")
        void errorEnProduccion() {
            List<PackValidationError> errores =
                    errores(cargar(enProduccion(origenDeLlavePorConfirmar(liquidadorBase()))), BANCO);
            assertThat(errores).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V6");
                assertThat(e.jsonPointer()).isEqualTo("/campos/1/origen");
            });
        }

        @Test
        @DisplayName("V6 En producción, una cuenta contable por confirmar deshabilita el pack")
        void cuentaEnProduccion() {
            ContenidoPack pack = cambiar(
                    enProduccion(liquidadorBase()),
                    "contabilizacion.yaml",
                    "transitoria: \"cuenta-prueba\"",
                    "transitoria: POR_CONFIRMAR");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.jsonPointer()).isEqualTo("/contabilizacion/cuentas/transitoria"));
        }

        @Test
        @DisplayName("V6 En producción, la llave por confirmar en la contraparte del pack común también lo deshabilita")
        void llaveEnLaContraparte() {
            ContenidoPack comun =
                    cambiar(comunBase(), "layouts/cxc-prueba.yaml", "origen: autorizacion,", "origen: POR_CONFIRMAR,");
            PackLoadReport reporte = cargador.cargar(comun, List.of(enProduccion(liquidadorBase())), COMMIT);
            assertThat(errores(reporte, BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V6");
                assertThat(e.archivo()).isEqualTo("common/layouts/cxc-prueba.yaml");
            });
        }

        @Test
        @DisplayName("V6 En borrador, la llave por confirmar en la contraparte es un aviso crítico de este pack")
        void llaveEnLaContraparteEnBorrador() {
            ContenidoPack comun =
                    cambiar(comunBase(), "layouts/cxc-prueba.yaml", "origen: autorizacion,", "origen: POR_CONFIRMAR,");
            PackLoadReport reporte = cargador.cargar(comun, List.of(liquidadorBase()), COMMIT);
            assertThat(reporte.habilitados()).containsKey(BANCO);
            assertThat(reporte.advertencias()).anySatisfy(a -> {
                assertThat(a.archivo()).isEqualTo("common/layouts/cxc-prueba.yaml");
                assertThat(a.mensaje()).contains("'autorizacion', un campo crítico");
            });
        }

        @Test
        @DisplayName("V6 Un texto por confirmar que no es crítico es solo un aviso, también en producción")
        void noCritico() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(),
                    CALCULOS,
                    "catalogo_causales: \"Catálogo de prueba\"",
                    "catalogo_causales: POR_CONFIRMAR");
            PackLoadReport reporte = cargar(pack);
            assertThat(reporte.habilitados()).containsKey(BANCO);
            assertThat(reporte.advertencias())
                    .anySatisfy(a -> assertThat(a.jsonPointer()).isEqualTo("/calculos/rechazos/catalogo_causales"));
        }

        private static final String CXC = "layouts/cxc-prueba.yaml";
        private static final String VOUCHER = "origen: voucher,      destino: voucher,";

        @Test
        @DisplayName("V6 En borrador, un nombre de columna provisional junto a un POR_CONFIRMAR es un aviso (AP-188)")
        void origenProvisionalEnBorrador() {
            ContenidoPack comun = cambiar(
                    comunBase(), CXC, VOUCHER, "origen: POR_CONFIRMAR, origen_provisional: vale, destino: voucher,");

            PackLoadReport reporte = cargador.cargar(comun, List.of(liquidadorBase()), COMMIT);

            assertThat(reporte.comun()).isPresent();
            assertThat(reporte.advertencias()).anySatisfy(a -> {
                assertThat(a.reglaId()).isEqualTo("V6");
                assertThat(a.bloqueante()).isFalse();
                assertThat(a.jsonPointer()).isEqualTo("/campos/1/origen_provisional");
                assertThat(a.mensaje()).contains("'vale'");
            });
            assertThat(reporte.comun()
                            .get()
                            .layouts()
                            .getFirst()
                            .campos()
                            .get(1)
                            .columna())
                    .contains("vale");
        }

        @Test
        @DisplayName("V6 Un nombre de columna provisional junto a un origen conocido deshabilita el pack")
        void origenProvisionalConOrigenConocido() {
            ContenidoPack comun =
                    cambiar(comunBase(), CXC, VOUCHER, "origen: voucher, origen_provisional: vale, destino: voucher,");

            PackLoadReport reporte = cargador.cargar(comun, List.of(), COMMIT);

            assertThat(reporte.comun()).isEmpty();
            assertThat(reporte.deshabilitados().get(BankPackLoader.CARPETA_COMUN))
                    .anySatisfy(e -> {
                        assertThat(e.reglaId()).isEqualTo("V6");
                        assertThat(e.jsonPointer()).isEqualTo("/campos/1/origen_provisional");
                    });
        }

        @Test
        @DisplayName("V6 En producción, un formato provisional deshabilita el pack: es solo para datos sintéticos")
        void formatoProvisionalEnProduccion() {
            ContenidoPack comun = cambiar(
                    cambiar(
                            comunBase(),
                            CXC,
                            "formato: csv, encoding",
                            "formato: POR_CONFIRMAR, formato_provisional: csv, encoding"),
                    "common.yaml",
                    "modo: borrador",
                    "modo: produccion");

            PackLoadReport reporte = cargador.cargar(comun, List.of(), COMMIT);

            assertThat(reporte.comun()).isEmpty();
            assertThat(reporte.deshabilitados().get(BankPackLoader.CARPETA_COMUN))
                    .anySatisfy(e -> {
                        assertThat(e.reglaId()).isEqualTo("V6");
                        assertThat(e.jsonPointer()).isEqualTo("/archivo/formato_provisional");
                        assertThat(e.mensaje()).contains("producción");
                    });
        }
    }

    @Test
    @DisplayName("AP-190 El pack común da el valor por omisión de sus parámetros: textos, listas y verdadero o falso")
    void parametrosDelComun() {
        ContenidoPack comun = cambiar(comunBase(), "common.yaml", "descripcion: \"Pack común de prueba\"", """
                descripcion: "Pack común de prueba"
                parametros:
                  perfiles_excluidos: { valor: ["perfil uno", "perfil dos"], fuente: "prueba" }
                  moneda: { valor: "USD", fuente: "prueba" }
                  activo: { valor: true, fuente: "prueba" }""");

        BankPack pack = cargador.cargar(comun, List.of(), COMMIT).comun().orElseThrow();

        assertThat(pack.parametros())
                .containsEntry(
                        "perfiles_excluidos",
                        Valor.lista(List.of(Valor.texto("perfil uno"), Valor.texto("perfil dos"))))
                .containsEntry("moneda", Valor.texto("USD"))
                .containsEntry("activo", Valor.booleano(true));
        assertThat(cargador.cargar(comunBase(), List.of(), COMMIT)
                        .comun()
                        .orElseThrow()
                        .parametros())
                .isEmpty();
    }

    @Test
    @DisplayName("AP-190 Un parámetro con un número se rechaza: los importes nunca van en coma flotante (R-09)")
    void parametroNumerico() {
        ContenidoPack comun = cambiar(
                comunBase(),
                "common.yaml",
                "descripcion: \"Pack común de prueba\"",
                "descripcion: \"Pack común de prueba\"\nparametros: { tope: { valor: 10.5, fuente: \"prueba\" } }");

        PackLoadReport reporte = cargador.cargar(comun, List.of(), COMMIT);

        assertThat(reporte.comun()).isEmpty();
        assertThat(reglas(reporte.deshabilitados().get(BankPackLoader.CARPETA_COMUN)))
                .contains("V1");
    }

    @Test
    @DisplayName(
            "CP-019-02-9 Los niveles del cruce salen del pack en su orden, cada uno con sus llaves, con si pide"
                    + " confirmación, con si señala las varias líneas (AP-364) y con su margen de fecha (AP-402); las llaves de todos se normalizan")
    void nivelesDeCruce() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                MATCHING,
                "  catalogo_motivos_error:",
                "    - { id: por-valor, tipo: debil, llaves: [lote, voucher, valor_total],"
                        + " requiere_validacion_manual: true }\n"
                        + "    - { id: revisado, tipo: exacto, llaves: [valor_pago], requiere_validacion_manual: true,"
                        + " varias_lineas: true }\n"
                        + "    - { id: con-fecha, tipo: exacto, llaves: [lote], requiere_validacion_manual: false,"
                        + " tolerancias: { fecha_dias: 2 } }\n"
                        + "    - { id: sin-duda, tipo: exacto, llaves: [lote, valor_total],"
                        + " requiere_validacion_manual: false, unica_por: [lote], con_dato: [autorizacion] }\n"
                        + "  catalogo_motivos_error:");

        BankPack banco = cargador.cargar(comunConFechaDelVale(), List.of(pack), COMMIT)
                .habilitados()
                .get(BANCO);

        assertThat(banco.nivelesDeCruce())
                .containsExactly(
                        new NivelDeCruce("exacto", false, List.of("lote", "voucher", "autorizacion"), false),
                        new NivelDeCruce("por-valor", true, List.of("lote", "voucher", "valor_total"), true),
                        new NivelDeCruce("revisado", false, List.of("valor_pago"), true, true),
                        new NivelDeCruce("con-fecha", false, List.of("lote"), false, false, OptionalInt.of(2)),
                        new NivelDeCruce(
                                "sin-duda",
                                false,
                                List.of("lote", "valor_total"),
                                false,
                                false,
                                OptionalInt.empty(),
                                List.of("lote"),
                                List.of("autorizacion")));
        assertThat(banco.llavesDeCruce())
                .as("el nivel con margen compara la fecha del vale, aunque no sea su llave (AP-402)")
                .containsExactly("lote", "voucher", "autorizacion", "valor_total", "valor_pago", "fecha_vale");
    }

    @Test
    @DisplayName("V7 Un nivel débil sin validación de una persona")
    void debilSinValidacionManual() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                MATCHING,
                "  catalogo_motivos_error:",
                "    - { id: debil, tipo: debil, llaves: [valor_total], requiere_validacion_manual: false }\n"
                        + "  catalogo_motivos_error:");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V7");
            assertThat(e.jsonPointer()).isEqualTo("/matching/niveles/1/requiere_validacion_manual");
        });
    }

    @Test
    @DisplayName("V9 matching.yaml no puede declarar la ecuación de control")
    void ecuacionDeControl() {
        ContenidoPack pack = cambiar(
                liquidadorBase(),
                MATCHING,
                "  nivel_conciliacion: voucher",
                "  nivel_conciliacion: voucher\n  ecuacion_control: libre");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V9");
            assertThat(e.jsonPointer()).isEqualTo("/matching/ecuacion_control");
        });
    }

    @Nested
    @DisplayName("El catálogo de causales de rechazo (HU-035; AP-280)")
    class CatalogoDeCausalesDelPack {

        private static final String RECHAZOS =
                "  rechazos: { columna_causal: causal_rechazo, catalogo_causales: \"Catálogo de prueba\","
                        + " tratamiento: \"Separar\" }";
        private static final String CONDICION = "causal_rechazo != null and causal_rechazo != '0'";

        private ContenidoPack conCatalogo(String... causales) {
            StringBuilder lista = new StringBuilder();
            for (String causal : causales) {
                lista.append("        - ").append(causal).append('\n');
            }
            return cambiar(
                    liquidadorBase(),
                    CALCULOS,
                    RECHAZOS,
                    "  rechazos:\n    columna_causal: causal_rechazo\n    condicion: \"" + CONDICION + "\"\n"
                            + "    catalogo_causales:\n      fuente: \"Catálogo sintético\"\n      causales:\n"
                            + lista
                            + "    tratamiento: \"Separar\"");
        }

        @Test
        @DisplayName("CP-035-02-8 Un catálogo válido se despliega con sus textos; uno en texto no es catálogo")
        void valido() {
            BankPack pack = cargar(conCatalogo(
                            "{ codigo: \"1\", descripcion: \"PRODUCTO ESPECIAL\", abreviada: \"PROD. ESPECIAL\" }",
                            "{ codigo: \"28\", descripcion: \"Autorizacion negada\" }"))
                    .habilitados()
                    .get(BANCO);

            assertThat(pack.catalogoDeCausales()).hasValueSatisfying(catalogo -> {
                assertThat(catalogo.causales().keySet()).containsExactly("1", "28");
                assertThat(catalogo.buscar("28"))
                        .map(CatalogoDeCausales.Causal::descripcion)
                        .contains("Autorizacion negada");
            });
            assertThat(cargar(liquidadorBase()).habilitados().get(BANCO).catalogoDeCausales())
                    .as("el catálogo en texto (por ejemplo, POR_CONFIRMAR) no explica causales")
                    .isEmpty();
        }

        @Test
        @DisplayName("CP-035-02-9 V1 Un código repetido, también con ceros a la izquierda, deshabilita el pack")
        void repetido() {
            ContenidoPack pack = conCatalogo(
                    "{ codigo: \"28\", descripcion: \"Autorizacion negada\" }",
                    "{ codigo: \"028\", descripcion: \"Otra\" }");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.jsonPointer()).isEqualTo("/calculos/rechazos/catalogo_causales/causales/1/codigo");
            });
        }

        @Test
        @DisplayName("CP-035-02-10 V1 El código es un número escrito como texto, según el esquema")
        void codigoNoNumerico() {
            ContenidoPack pack = conCatalogo("{ codigo: \"A1\", descripcion: \"Letra\" }");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V1");
                assertThat(e.jsonPointer()).startsWith("/calculos/rechazos/catalogo_causales");
            });
        }

        @Test
        @DisplayName(
                "CP-035-02-11 V10 Una causal del catálogo que no cumple la condición de rechazo deshabilita el pack")
        void contradiceLaCondicion() {
            ContenidoPack pack = conCatalogo(
                    "{ codigo: \"28\", descripcion: \"Autorizacion negada\" }",
                    "{ codigo: \"0\", descripcion: \"Sin rechazo\" }");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V10");
                assertThat(e.jsonPointer()).isEqualTo("/calculos/rechazos/catalogo_causales/causales/1/codigo");
                assertThat(e.mensaje()).contains("no cumple la condición de rechazo");
            });
        }
    }

    @Nested
    @DisplayName("V10 Cada expresión compila en el evaluador propio (DEC-009, DEC-061)")
    class V10 {

        private static final String FILTRO = "condicion: \"tipo_registro == '1'\"";

        @Test
        @DisplayName("V10 Las expresiones válidas compilan sin avisos")
        void compilan() {
            PackLoadReport reporte = cargar(liquidadorBase());
            assertThat(reporte.habilitados()).containsKey(BANCO);
            assertThat(reporte.advertencias())
                    .noneSatisfy(a -> assertThat(a.reglaId()).isEqualTo("V10"));
        }

        @Test
        @DisplayName("V10 En producción, un pack con sus expresiones compiladas se habilita")
        void produccionConExpresionesValidas() {
            ContenidoPack pack = cambiar(liquidadorBase(), BANK, "modo: borrador", "modo: produccion");
            BankPack desplegado = cargar(pack).habilitados().get(BANCO);
            assertThat(desplegado.modo()).isEqualTo(ModoPack.PRODUCCION);
        }

        @Test
        @DisplayName("V10 Una expresión que no compila deshabilita el pack, también en borrador")
        void noCompila() {
            ContenidoPack pack = cambiar(liquidadorBase(), LAYOUT, FILTRO, "condicion: \"tipo_registro = '1'\"");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V10");
                assertThat(e.jsonPointer()).isEqualTo("/filtros_exclusion/0/condicion");
                assertThat(e.mensaje()).startsWith("La expresión no compila");
            });
        }

        @Test
        @DisplayName("V10 Una expresión con un campo que no es canónico")
        void campoNoCanonico() {
            ContenidoPack pack = cambiar(liquidadorBase(), LAYOUT, FILTRO, "condicion: \"inventado == '1'\"");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).contains("'inventado' no es un campo canónico"));
        }

        @Test
        @DisplayName("V10 Una condición que no da verdadero o falso")
        void condicionNoBooleana() {
            ContenidoPack pack = cambiar(liquidadorBase(), LAYOUT, FILTRO, "condicion: \"tipo_registro\"");
            assertThat(errores(cargar(pack), BANCO))
                    .anySatisfy(e -> assertThat(e.mensaje()).contains("tiene que dar verdadero o falso"));
        }

        @Test
        @DisplayName("V10 Una fórmula con una función fuera de la lista cerrada")
        void funcionFueraDeLaLista() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(),
                    CALCULOS,
                    "expresion: \"valor_total == comision + valor_pago\"",
                    "expresion: \"dia_semana(valor_total) == 1\"");
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.jsonPointer()).isEqualTo("/calculos/formulas/0/expresion");
                assertThat(e.mensaje()).contains("lista de funciones");
            });
        }

        @Test
        @DisplayName("V10 Una columna de plantilla que es una expresión se compila")
        void expresionEnPlantilla() {
            ContenidoPack valida = cambiar(
                    liquidadorBase(),
                    "contabilizacion.yaml",
                    "fuente: \"'PAGO'\"",
                    "fuente: \"ultimos_digitos(lote, 4)\"");
            assertThat(cargar(valida).habilitados()).containsKey(BANCO);
            ContenidoPack invalida =
                    cambiar(liquidadorBase(), "contabilizacion.yaml", "fuente: \"'PAGO'\"", "fuente: \"lote + 1\"");
            assertThat(errores(cargar(invalida), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V10");
                assertThat(e.jsonPointer()).isEqualTo("/contabilizacion/plantillas/0/columnas/1/fuente");
            });
        }
    }

    @Nested
    @DisplayName("V11 Estados de cuenta inmutables y complementos con su unión")
    class V11 {

        private static final String ESTADO = """
                layout: { id: estado, descripcion: "Estado de cuenta de prueba", rol: estado_cuenta, inmutable: false }
                fuente: { canal: carga_manual }
                archivo: { formato: csv, encoding: utf-8, delimitador: ",", tiene_cabecera: true }
                campos:
                  - { origen: VALOR, destino: valor_total, tipo: decimal }
                """;

        @Test
        @DisplayName("V11 Un estado de cuenta que no es inmutable")
        void estadoMutable() {
            ContenidoPack pack = con(liquidadorBase(), "layouts/estado.yaml", ESTADO);
            assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
                assertThat(e.reglaId()).isEqualTo("V11");
                assertThat(e.jsonPointer()).isEqualTo("/layout/inmutable");
            });
        }

        @Test
        @DisplayName("V11 Un complemento de liquidación sin las llaves de su unión")
        void complementoSinUnion() {
            String complemento = ESTADO.replace("id: estado", "id: complemento")
                    .replace("rol: estado_cuenta, inmutable: false", "rol: complemento_liquidacion");
            assertThat(errores(cargar(con(liquidadorBase(), "layouts/complemento.yaml", complemento)), BANCO))
                    .anySatisfy(e -> assertThat(e.jsonPointer()).isEqualTo("/union"));
        }
    }

    @Test
    @DisplayName("V12 Un calendario de feriados que no existe en el pack común")
    void feriadosInexistentes() {
        ContenidoPack pack =
                cambiar(liquidadorBase(), BANK, "common/feriados-prueba.yaml", "common/feriados-otro.yaml");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V12");
            assertThat(e.jsonPointer()).isEqualTo("/calendario/feriados_ref");
        });
    }

    @Test
    @DisplayName("VF-20 La marca no es llave de cruce")
    void marcaComoLlave() {
        ContenidoPack pack = cambiar(
                liquidadorBase(), MATCHING, "llaves: [lote, voucher, autorizacion]", "llaves: [lote, voucher, marca]");
        assertThat(errores(cargar(pack), BANCO)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("VF-20");
            assertThat(e.jsonPointer()).isEqualTo("/matching/niveles/0/llaves/2");
        });
    }

    @Test
    @DisplayName("V3 Si el pack común no es válido, no se habilita ningún liquidador")
    void comunInvalido() {
        ContenidoPack comun = cambiar(
                comunBase(),
                "campos-canonicos.yaml",
                "valor_pago:     { tipo: decimal }",
                "valor_pago:     { tipo: moneda }");
        PackLoadReport reporte = cargador.cargar(comun, List.of(liquidadorBase()), COMMIT);
        assertThat(reporte.comun()).isEmpty();
        assertThat(reporte.deshabilitados()).containsKeys(BankPackLoader.CARPETA_COMUN, BANCO);
        assertThat(reporte.habilitados()).isEmpty();
    }

    @Test
    @DisplayName("RNF-014 Un pack inválido no impide habilitar los demás")
    void falloAislado() {
        ContenidoPack roto = enCarpeta(con(liquidadorBase(), BANK, "banco: [sin cerrar"), "otro-banco");
        PackLoadReport reporte = cargador.cargar(comunBase(), List.of(liquidadorBase(), roto), COMMIT);
        assertThat(reporte.habilitados()).containsOnlyKeys(BANCO);
        assertThat(reporte.deshabilitados()).containsOnlyKeys("otro-banco");
    }

    @Nested
    @DisplayName("La huella del pack (DOC-013 §3.1.6)")
    class Huella {

        private String huella(ContenidoPack pack) {
            return cargar(pack).habilitados().get(BANCO).ref().packHash();
        }

        @Test
        @DisplayName("No cambia con el orden de las claves, los comentarios ni el formato del YAML")
        void estable() {
            String reordenado = """
                    # mismo contenido, otro orden y otro formato
                    matching:
                      catalogo_motivos_error: [{ descripcion: "Sin registro", id: SIN_REGISTRO }]
                      niveles:
                        - requiere_validacion_manual: false
                          llaves: [lote, voucher, autorizacion]
                          tipo: exacto
                          id: exacto
                      nivel_conciliacion: voucher
                      universo_contraparte: { partidas_abiertas_todos_bancos: true }
                    """;
            assertThat(huella(con(liquidadorBase(), MATCHING, reordenado))).isEqualTo(huella(liquidadorBase()));
        }

        @Test
        @DisplayName("Cambia si cambia el contenido")
        void cambiaConElContenido() {
            ContenidoPack pack = cambiar(
                    liquidadorBase(), MATCHING, "nivel_conciliacion: voucher", "nivel_conciliacion: liquidacion");
            assertThat(huella(pack)).isNotEqualTo(huella(liquidadorBase()));
        }

        @Test
        @DisplayName("No depende del commit")
        void noDependeDelCommit() {
            PackLoadReport otro = cargador.cargar(comunBase(), List.of(liquidadorBase()), "otro-commit");
            assertThat(otro.habilitados().get(BANCO).ref().packHash()).isEqualTo(huella(liquidadorBase()));
        }
    }

    @Nested
    @DisplayName("Entradas que son un error de quien llama, no del pack")
    class Entradas {

        @Test
        @DisplayName("Sin commit no se carga nada")
        void sinCommit() {
            assertThatThrownBy(() -> cargador.cargar(comunBase(), List.of(), " "))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Un pack que llega dos veces")
        void repetido() {
            assertThatThrownBy(() -> cargador.cargar(comunBase(), List.of(liquidadorBase(), liquidadorBase()), COMMIT))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("llega dos veces");
        }

        @Test
        @DisplayName("El común con ámbito de liquidador")
        void comunEquivocado() {
            assertThatThrownBy(() -> cargador.cargar(liquidadorBase(), List.of(), COMMIT))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Una ruta que sale de la carpeta del pack")
        void rutaFuera() {
            assertThatThrownBy(() -> ContenidoPack.de(AmbitoPack.LIQUIDADOR, BANCO, Map.of("../bank.yaml", "x: 1")))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Falta un esquema")
        void faltaEsquema() {
            assertThatThrownBy(() -> new EsquemasPack(Map.of("bank.schema.json", "{}")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Falta el esquema");
        }
    }
}
