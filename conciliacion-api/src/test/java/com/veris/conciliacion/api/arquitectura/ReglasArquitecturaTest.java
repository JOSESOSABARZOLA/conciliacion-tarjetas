package com.veris.conciliacion.api.arquitectura;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.veris.conciliacion.api.AplicacionConciliacion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Reglas de arquitectura R-01 a R-08 (MODULE_RESPONSIBILITIES §3.2; DEC-008, DEC-030).
 *
 * <p>Viven en {@code conciliacion-api} porque es el único módulo que ve a los tres (R-04).
 * Las reglas cuyo conjunto de clases aún no existe no fallan por estar vacías: se aplican
 * solas cuando aparece el código. La primera prueba garantiza que la importación no está vacía.
 * Detalle y estado de cada regla: {@code docs/arquitectura/reglas.md}.
 */
@Tag("arquitectura")
@DisplayName("Reglas de arquitectura (R-01 a R-08)")
class ReglasArquitecturaTest {

    private static final String RAIZ = "com.veris.conciliacion";
    private static final String CORE = RAIZ + ".core..";
    private static final String BATCH = RAIZ + ".batch..";
    private static final String API = RAIZ + ".api..";
    private static final String API_WEB = RAIZ + ".api.web..";
    private static final String APLICACION = RAIZ + ".batch.aplicacion..";
    private static final String PERSISTENCIA = RAIZ + ".batch.persistencia..";
    private static final String PAQUETE_PERSISTENCIA = RAIZ + ".batch.persistencia.";
    private static final String PAQUETE_APLICACION = RAIZ + ".batch.aplicacion.";
    /** Subpaquete de la persistencia para lo que no tiene un único dueño (DEC-057). */
    private static final String COMPARTIDO = "compartido";

    private static final String PLUGINS = RAIZ + ".batch.plugins..";
    private static final String[] ADAPTADORES = {
        RAIZ + ".batch.ingestion..",
        RAIZ + ".batch.rpa..",
        RAIZ + ".batch.almacen..",
        RAIZ + ".batch.entrega..",
        PLUGINS
    };
    private static final String[] ACCESO_A_DATOS = {
        "org.springframework.jdbc..", "org.springframework.data..", "jakarta.persistence..", "java.sql.."
    };
    private static final String TRANSACCIONAL_SPRING = "org.springframework.transaction.annotation.Transactional";
    private static final String TRANSACCIONAL_JAKARTA = "jakarta.transaction.Transactional";

    private static JavaClasses clases;

    @BeforeAll
    static void importarClases() {
        clases = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(RAIZ);
    }

    @Test
    @DisplayName("La importación incluye la aplicación: las reglas no se comprueban sobre un conjunto vacío")
    void importacionIncluyeLaAplicacion() {
        assertThat(clases.contain(AplicacionConciliacion.class)).isTrue();
    }

    @Test
    @DisplayName("R-01 El núcleo no usa Spring, JPA ni JDBC")
    void r01NucleoSinSpringJpaNiJdbc() {
        noClasses()
                .that()
                .resideInAPackage(CORE)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "java.sql..")
                .because("el núcleo es Java puro (DEC-008)")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-02 El núcleo no depende de batch ni de api")
    void r02NucleoNoDependeDeBatchNiDeApi() {
        noClasses()
                .that()
                .resideInAPackage(CORE)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(BATCH, API)
                .because("el núcleo no depende de nadie (DEC-008)")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-03 Ningún paquete ni clase del núcleo lleva el nombre de un banco")
    void r03NucleoSinNombresDeBancos() throws IOException {
        Set<String> bancos = identificadoresDeBancos();
        assertThat(bancos).as("bancos de config/banks/").isNotEmpty();

        classes()
                .that()
                .resideInAPackage(CORE)
                .should(noLlevarElNombreDeUnBanco(bancos))
                .because("lo propio de cada banco va en su pack (DEC-008; NOM-05)")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-04 batch no depende de api")
    void r04BatchNoDependeDeApi() {
        noClasses()
                .that()
                .resideInAPackage(BATCH)
                .should()
                .dependOnClassesThat()
                .resideInAPackage(API)
                .because("las capas van de api a batch, nunca al revés (DEC-030)")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-05 Los controladores no usan persistencia, adaptadores ni acceso a datos")
    void r05ControladoresSoloUsanServicios() {
        noClasses()
                .that()
                .resideInAPackage(API_WEB)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(PERSISTENCIA)
                .orShould()
                .dependOnClassesThat()
                .resideInAnyPackage(ADAPTADORES)
                .orShould()
                .dependOnClassesThat()
                .resideInAnyPackage(ACCESO_A_DATOS)
                .because("los controladores solo usan servicios de aplicación (DEC-030)")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-06 La persistencia solo la usan los servicios de aplicación")
    void r06PersistenciaSoloDesdeServicios() {
        noClasses()
                .that()
                .resideOutsideOfPackages(APLICACION, PERSISTENCIA)
                .should()
                .dependOnClassesThat()
                .resideInAPackage(PERSISTENCIA)
                .because("el repositorio de una tabla lo usa el servicio de su componente dueño (DEC-008);"
                        + " el dueño de cada subpaquete lo comprueba la regla siguiente")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName(
            "R-06 Cada subpaquete de la persistencia lo usa solo el área de aplicación de su mismo nombre (DEC-057)")
    void r06PersistenciaPorDueno() {
        Set<String> areas = clases.stream()
                .map(JavaClass::getPackageName)
                .filter(paquete -> paquete.startsWith(PAQUETE_PERSISTENCIA))
                .map(paquete -> paquete.substring(PAQUETE_PERSISTENCIA.length()).split("\\.")[0])
                .filter(area -> !COMPARTIDO.equals(area))
                .collect(Collectors.toCollection(TreeSet::new));
        assertThat(areas).as("subpaquetes de batch.persistencia").isNotEmpty();
        for (String area : areas) {
            noClasses()
                    .that()
                    .resideOutsideOfPackages(PAQUETE_APLICACION + area + "..", PAQUETE_PERSISTENCIA + area + "..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(PAQUETE_PERSISTENCIA + area + "..")
                    .because("las tablas de «" + area + "» las escribe y las lee solo su componente dueño"
                            + " (DEC-057 p. 5); los demás pasan por su servicio")
                    .check(clases);
        }
    }

    @Test
    @DisplayName("R-07 Los plugins de parser no usan persistencia ni servicios")
    void r07PluginsSinPersistenciaNiServicios() {
        noClasses()
                .that()
                .resideInAPackage(PLUGINS)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(PERSISTENCIA, APLICACION)
                .orShould()
                .dependOnClassesThat()
                .resideInAnyPackage(ACCESO_A_DATOS)
                .because("un plugin solo lee el archivo; que implemente ParserPlugin se comprobará"
                        + " cuando exista esa interfaz")
                .allowEmptyShould(true)
                .check(clases);
    }

    @Test
    @DisplayName("R-08 Ninguna clase ni método de api abre transacciones")
    void r08SinTransaccionesEnApi() {
        ArchRule enClases = noClasses()
                .that()
                .resideInAPackage(API)
                .should()
                .beAnnotatedWith(TRANSACCIONAL_SPRING)
                .orShould()
                .beAnnotatedWith(TRANSACCIONAL_JAKARTA)
                .allowEmptyShould(true);
        ArchRule enMetodos = noMethods()
                .that()
                .areDeclaredInClassesThat()
                .resideInAPackage(API)
                .should()
                .beAnnotatedWith(TRANSACCIONAL_SPRING)
                .orShould()
                .beAnnotatedWith(TRANSACCIONAL_JAKARTA)
                .allowEmptyShould(true);

        CompositeArchRule.of(enClases)
                .and(enMetodos)
                .because("las transacciones se abren en los servicios de aplicación (TECHNICAL_DESIGN §6)")
                .check(clases);
    }

    /** Los identificadores de banco son los nombres de las carpetas de {@code config/banks/}. */
    private static Set<String> identificadoresDeBancos() throws IOException {
        Path carpeta = Path.of(System.getProperty("basedir", "."), "..", "config", "banks")
                .normalize();
        try (Stream<Path> entradas = Files.list(carpeta)) {
            return entradas.filter(Files::isDirectory)
                    .map(ruta -> ruta.getFileName().toString().toLowerCase(Locale.ROOT))
                    .filter(nombre -> !nombre.startsWith("."))
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private static ArchCondition<JavaClass> noLlevarElNombreDeUnBanco(Set<String> bancos) {
        return new ArchCondition<>("no llevar en su paquete ni en su nombre el de un banco " + bancos) {
            @Override
            public void check(JavaClass clase, ConditionEvents eventos) {
                String nombre = clase.getName().toLowerCase(Locale.ROOT);
                for (String banco : bancos) {
                    if (nombre.contains(banco)) {
                        eventos.add(
                                SimpleConditionEvent.violated(clase, clase.getName() + " contiene «" + banco + "»"));
                    }
                }
            }
        };
    }
}
