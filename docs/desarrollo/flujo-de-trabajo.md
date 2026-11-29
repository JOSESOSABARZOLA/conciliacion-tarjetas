# Flujo de trabajo

| Tema | Regla |
|---|---|
| Rama principal | `main`, protegida; siempre construye y pasa las pruebas |
| Ramas de trabajo | `feature/VCTDC-<n>-<descripción>`, `fix/…`, `chore/…`; de 2 a 3 días como máximo |
| Commits | Conventional Commits en español: `feat(diners): excluir registros tipo 1 y 3`, con el pie `Refs: VCTDC-<n>` |
| Solicitudes de cambio | Todo cambio entra por una; nada directo a `main`. Pequeñas; con la lista de [plantilla-pr.md](plantilla-pr.md) |
| Revisión | Cruzada entre backend y frontend. Lo monetario, los packs, los golden files, las migraciones, la seguridad, el contrato, la integración continua, Docker y las dependencias nuevas los aprueba el líder técnico |
| Integración | Solo *squash*, con la verificación en verde. La hace el líder técnico |
| Etiquetas | `vX.Y.Z` y `vX.Y.Z-rc.N` (versiones), `<liquidador>-v<n>` (liquidador aceptado), `hito-<n>` (hito entregado). Las crea el líder técnico |
| Contrato | Un cambio de la API empieza por una solicitud de cambio que solo modifica `contrato/` |

## Lo que necesita aprobación previa

Migraciones, contrato, golden files, Dockerfiles y compose, integración continua, dependencias nuevas y la configuración de Claude Code (`CLAUDE.md`, `.claude/`).

## Lo que solo hace el líder técnico

Empujar a `main` e integrar, crear etiquetas, borrar ramas remotas, reescribir historia publicada, desplegar, crear recursos en la nube y ejecutar migraciones destructivas. Claude Code nunca lo hace: prepara el comando para que lo ejecute el líder técnico.

## Primer commit

El primer commit del repositorio se hizo directamente en `main`, porque todavía no había remoto ni solicitudes de cambio. Desde el segundo, todo cambio va por una rama y una solicitud de cambio.
