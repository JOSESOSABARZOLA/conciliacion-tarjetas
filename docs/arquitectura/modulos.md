# Módulos y reglas de arquitectura

## Módulos

| Módulo | Paquete | Qué contiene | Depende de |
|---|---|---|---|
| `conciliacion-core` | `com.veris.conciliacion.core` | Dominio puro: modelo canónico, packs, lectura declarativa, cruce, cálculos, errores, sobrantes, estado de cuenta, calendario, ecuación de control, serialización al ERP, evaluador de expresiones; los siete puertos | Nada |
| `conciliacion-batch` | `com.veris.conciliacion.batch` | Servicios de aplicación y de consulta, persistencia, procesos de Spring Batch, recepción por SFTP, orquestación del RPA, almacén, entrega al ERP, plugins de parser, configuración | `core` |
| `conciliacion-api` | `com.veris.conciliacion.api` | Controladores, DTO, errores, avance por SSE, seguridad, la aplicación Spring Boot y las migraciones | `batch`, `core` |
| `angular-workspace/projects/panel` | — | El panel | La API, por el contrato |
| `conciliacion-rpa` | `com.veris.conciliacion.rpa` | Trabajador del RPA (Hito 3; aún no existe) | Por definir |

## Reglas (R-01 a R-10)

| Regla | Cómo se verifica |
|---|---|
| R-01. El núcleo no importa Spring, JPA ni JDBC | ArchUnit |
| R-02. El núcleo no depende de `batch` ni de `api` | ArchUnit y el POM |
| R-03. Ningún paquete ni clase del núcleo lleva el nombre de un banco | ArchUnit y revisión |
| R-04. `batch` no depende de `api` | ArchUnit y el POM |
| R-05. Los controladores solo usan servicios de aplicación | ArchUnit |
| R-06. El repositorio de una tabla solo lo usa el servicio de su componente dueño | ArchUnit |
| R-07. Los plugins de parser solo implementan `ParserPlugin` | ArchUnit |
| R-08. Las transacciones se abren en los servicios, nunca en los controladores | ArchUnit |
| R-09. Sin `double` ni `float` en importes; sin `Date`, `Calendar` ni `SimpleDateFormat`; sin `System.out` | Checkstyle |
| R-10. El panel no recalcula cifras ni usa `any` sin justificar | Revisión y reglas de estilo |

Las pruebas de ArchUnit y las reglas de Checkstyle llegan con sus tareas; hoy las dependencias entre módulos ya las impone el POM.
