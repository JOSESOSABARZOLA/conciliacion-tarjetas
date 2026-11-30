# Scripts

| Carpeta | Qué |
|---|---|
| `calidad/` | `verificar-todo.sh`: lo mismo que hará la integración continua, en local. Mientras no exista, cada solicitud de cambio adjunta su salida |
| `local/` | Levantar y detener el entorno local (cuando exista el compose) |
| `datos/` | `generar-sinteticos.sh`: la entrega sintética de Diners, el reporte de BC y el manifiesto de casos para las pruebas funcionales (TSK-040). La anonimización (HU-063), reservada. Nunca se ejecuta en la integración continua |
| `despliegue/` | (reservado) comandos que ejecuta solo el líder técnico |

Reglas: bash con `set -euo pipefail` y `--help`; idempotentes; sin secretos ni valores reales; `local/` y `calidad/` no tocan ningún ambiente compartido; lo que ya hace Maven o Angular no se duplica.
