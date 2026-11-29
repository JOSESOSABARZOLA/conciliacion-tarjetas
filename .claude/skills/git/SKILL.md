---
name: git
description: Prepara ramas, commits y la descripción de una solicitud de cambio de la conciliación de tarjetas con las convenciones del proyecto. Úsala al empezar una tarea, al hacer commit o al preparar una solicitud de cambio.
---

# Git

1. **Rama** desde `main`: `feature/VCTDC-<n>-<descripción>`, `fix/…` o `chore/…`, en español, minúsculas, con guiones, hasta cinco palabras.
2. **Commit:** `<tipo>(<alcance>): <resumen>` en español e imperativo, con el pie `Refs: VCTDC-<n>`. Tipos: `feat`, `fix`, `test`, `docs`, `refactor`, `chore`, `build`, `ci`. Alcances: un módulo (`core`, `batch`, `api`, `rpa`, `panel`, `config`, `db`, `contrato`, `docker`, `ci`, `docs`) o un liquidador.
3. **Antes del commit:** Gitleaks y `scripts/calidad/verificar-todo.sh`.
4. **Descripción de la solicitud de cambio** con `docs/desarrollo/plantilla-pr.md`.
5. **Nunca**: empujar, integrar en ramas compartidas, `reset --hard`, `clean -f`, borrar ramas remotas, reescribir historia publicada ni tocar etiquetas. Se preparan como comandos para el líder técnico.
