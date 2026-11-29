#!/usr/bin/env bash
# Bloquea, antes de ejecutarlas, las operaciones reservadas al líder técnico (DEC-055).
#
# Claude Code envía la llamada como JSON por la entrada estándar; salir con 2 la bloquea y el
# texto de la salida de error explica por qué. Busca sobre toda la llamada, de modo que puede
# bloquear de más: es preferible a dejar pasar.
set -u
entrada="$(cat)"
patrones=(
  'git[^"]*[[:space:]]push([[:space:]]|")'
  'git[^"]*[[:space:]]merge([[:space:]]|")'
  'git[^"]*[[:space:]]reset[[:space:]]+--hard'
  'git[^"]*[[:space:]]clean[[:space:]]+-[[:alpha:]]*f'
  'git[^"]*[[:space:]](filter-repo|filter-branch)'
  '(^|[^[:alnum:]_-])aws[[:space:]]'
  'docker[[:space:]]+(push|login)'
  'flyway[:[:space:]]+(clean|repair)'
  '(drop|truncate)[[:space:]]+(table|schema|database)'
  'alter[[:space:]]+table[^"]*drop[[:space:]]+column'
)
for p in "${patrones[@]}"; do
  if printf '%s' "$entrada" | grep -Eqi -- "$p"; then
    echo "Bloqueado por el hook del proyecto: operación reservada al líder técnico. Prepara el comando para que lo ejecute él." >&2
    exit 2
  fi
done
exit 0
