# Reglas de arquitectura (R-01 a R-10)

Las reglas que protegen las capas y el núcleo (DEC-008, DEC-030). Una violación rompe la construcción. R-01 a R-08 se comprueban con ArchUnit en `conciliacion-api/src/test/java/com/veris/conciliacion/api/arquitectura/ReglasArquitecturaTest.java`, con la etiqueta `arquitectura`, en cada `mvn -B verify`. Las pruebas viven en `conciliacion-api` porque es el único módulo que ve a los tres (R-04).

## Reglas

| Regla | Qué se comprueba | Cómo | Estado |
|---|---|---|---|
| R-01 | El núcleo (`core`) no depende de `org.springframework..`, `jakarta.persistence..` ni `java.sql..` | ArchUnit | Activa |
| R-02 | El núcleo no depende de `batch` ni de `api` | ArchUnit; el POM ya lo impide al compilar | Activa |
| R-03 | Ningún paquete ni clase del núcleo contiene el identificador de un banco, sin distinguir mayúsculas. La lista son las carpetas de `config/banks/`: un pack nuevo queda cubierto sin tocar la prueba | ArchUnit; los textos y las pruebas del núcleo, en la revisión de código | Activa |
| R-04 | `batch` no depende de `api` | ArchUnit; el POM ya lo impide al compilar | Activa |
| R-05 | Las clases de `api.web` no usan `batch.persistencia`, los adaptadores (`batch.ingestion`, `rpa`, `almacen`, `entrega`, `plugins`) ni el acceso a datos (Spring JDBC, Spring Data, JPA, `java.sql`) | ArchUnit | Escrita; se aplica cuando haya controladores |
| R-06 | `batch.persistencia` solo la usan `batch.aplicacion` y la propia persistencia. Por DEC-057, tampoco la usan los pasos del job (`batch.corrida`) ni los procesos programados (`batch.jobs`): el escritor de cada paso entrega el bloque al puerto "Resultados de la corrida", que lo reparte entre los servicios dueños | ArchUnit | Activa, también por dueño: cada subpaquete de `batch.persistencia` lo usa solo el área de `batch.aplicacion` con el mismo nombre; `persistencia.compartido` queda para lo que no tiene un único dueño (DEC-057 p. 5) |
| R-07 | Las clases de `batch.plugins` no usan persistencia, servicios de aplicación ni acceso a datos | ArchUnit | Parcial: "solo implementan `ParserPlugin`" se añade cuando exista la interfaz |
| R-08 | Ninguna clase ni método de `api` lleva `@Transactional` (de Spring o de Jakarta) | ArchUnit | Escrita; se aplica cuando haya clases con transacciones |
| R-09 | Sin `double`, `float`, `Double`, `Float` ni literales decimales en ningún código, porque Checkstyle no distingue qué es un importe. Sin `Date`, `Calendar`, `GregorianCalendar`, `SimpleDateFormat` ni `java.sql.Date`, `Timestamp` o `Time`. Sin `System.out`, `System.err` ni `printStackTrace` | Checkstyle (`build-tools/checkstyle/checkstyle.xml`), en la fase `validate`, sobre el código principal y las pruebas | Activa |
| R-10 | `any` explícito prohibido y `parseFloat` prohibido en el panel. Que el panel no recalcule cifras se comprueba además en la revisión y en las pruebas de punta a punta | `ng lint` (`angular-workspace/eslint.config.js`) y revisión | Activa en lo que el lint puede ver |

## Reglas sin clases que comprobar

Mientras un paquete no tiene clases, su regla pasa sin comprobar nada (`allowEmptyShould`) y empieza a aplicarse sola cuando aparece el código. Para que eso no oculte un error de importación, la primera prueba exige que la importación contenga `AplicacionConciliacion`.

## Cómo leer un fallo

ArchUnit nombra la regla y cada dependencia que la rompe, con la clase, el método y la línea. Por ejemplo:

```text
Rule 'no classes that reside in a package 'com.veris.conciliacion.core..' should depend on classes that
reside in any package ['org.springframework..', 'jakarta.persistence..', 'java.sql..'], because el núcleo
es Java puro (DEC-008)' was violated (1 times):
Method <com.veris.conciliacion.core.ejemplo.Lector.conexion()> has return type <java.sql.Connection>
```

Se corrige el código, no la regla. Cambiar o exceptuar una regla es un cambio de arquitectura y lo aprueba el líder técnico.

## Excepciones a R-09 y R-10

Solo en el sitio exacto, con su motivo, y las aprueba el revisor:

- **Java:** `@SuppressWarnings("checkstyle:<id>")` sobre la declaración, con un comentario que diga por qué. Los `<id>` son los de `checkstyle.xml`: `r09-coma-flotante`, `r09-literal-decimal`, `r09-tipo`, `r09-import`, `r09-instancia`, `r09-salida-estandar` y `r09-traza`.
- **Panel:** `// eslint-disable-next-line <regla> -- <motivo>`. Una excepción que ya no hace falta es error del lint.

## Para ejecutarlas solas

```bash
mvn -B -pl conciliacion-api -am test -Dtest=ReglasArquitecturaTest -Dsurefire.failIfNoSpecifiedTests=false
```
