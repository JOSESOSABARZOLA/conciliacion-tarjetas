# Git

- Desarrollo en tronco: `main` siempre construye; ramas cortas `feature/VCTDC-<n>-<descripción>`, `fix/…` o `chore/…`, de 2 a 3 días.
- Commits Conventional Commits en español, con alcance y el pie `Refs: VCTDC-<n>`: `feat(diners): excluir registros tipo 1 y 3`.
- Todo cambio entra por una solicitud de cambio revisada, con la lista de `docs/desarrollo/plantilla-pr.md`; se integra con *squash*.
- **Claude Code puede** crear ramas y commits locales dentro de la tarea.
- **Claude Code nunca**: empuja, integra en ramas compartidas, usa `reset --hard` o `clean -f`, borra ramas remotas, rehace ni reescribe historia publicada, ni crea o mueve etiquetas. Prepara el comando para que lo ejecute el líder técnico.
- Las etiquetas (`vX.Y.Z`, `<liquidador>-v<n>`, `hito-<n>`) las crea el líder técnico.
