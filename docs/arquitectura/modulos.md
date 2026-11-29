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

Las reglas de arquitectura, cómo se comprueba cada una y su estado están en [reglas.md](reglas.md). R-01 a R-08 se comprueban con ArchUnit, R-09 con Checkstyle y R-10 con `ng lint`, en cada construcción.
