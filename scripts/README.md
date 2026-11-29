# Scripts

| Carpeta | Qué |
|---|---|
| `calidad/` | `verificar-todo.sh`: lo mismo que hará la integración continua, en local. Mientras no exista, cada solicitud de cambio adjunta su salida |
| `local/` | Levantar y detener el entorno local (cuando exista el compose) |
| `datos/` | (reservado) generador de datos sintéticos y anonimización. Nunca se ejecuta en la integración continua |
| `despliegue/` | (reservado) comandos que ejecuta solo el líder técnico |

Reglas: bash con `set -euo pipefail` y `--help`; idempotentes; sin secretos ni valores reales; `local/` y `calidad/` no tocan ningún ambiente compartido; lo que ya hace Maven o Angular no se duplica.
