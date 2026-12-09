#!/usr/bin/env bash
# Verificación local completa: construye y prueba el backend y el panel, como lo hará la
# integración continua. Mientras esta no exista, cada solicitud de cambio adjunta su salida.
set -euo pipefail

if [[ "${1:-}" == "--help" || "${1:-}" == "-h" ]]; then
  cat <<'AYUDA'
Uso: scripts/calidad/verificar-todo.sh

Comprueba las versiones de Java (21) y Node.js (24), y ejecuta:
  1. mvn -B verify      (backend: Checkstyle, compilación, pruebas, cobertura con JaCoCo y formato con Spotless),
                        sin el SPRING_PROFILES_ACTIVE de la terminal
  2. npm ci; ng lint; ng build --configuration production; ng test --watch=false --coverage   (panel)
Informes de cobertura: <módulo>/target/site/jacoco/index.html y angular-workspace/coverage/panel/index.html.
No se conecta a ningún ambiente compartido ni usa secretos.
AYUDA
  exit 0
fi

raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

java_mayor="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
if [[ "$java_mayor" != "21" ]]; then
  echo "Se necesita Java 21 (Temurin); se encontró: ${java_mayor:-ninguno}" >&2
  exit 1
fi
node_mayor="$(node -v 2>/dev/null | sed 's/^v\([0-9]*\).*/\1/')"
if [[ "$node_mayor" != "24" ]]; then
  echo "Se necesita Node.js 24 LTS; se encontró: ${node_mayor:-ninguno}" >&2
  exit 1
fi

echo "== Backend: mvn -B verify"
# Sin el perfil de la terminal: con .env cargado sería «local», y las pruebas que comprueban lo que no existe fuera
# de él (CP-SEC012-1) fallarían según desde dónde se ejecute el script (AP-307).
(cd "$raiz" && env -u SPRING_PROFILES_ACTIVE mvn -B verify)

echo "== Panel: npm ci, ng lint, ng build, ng test"
(cd "$raiz/angular-workspace" \
  && npm ci --no-fund --no-audit \
  && npx ng lint \
  && npx ng build --configuration production \
  && npx ng test --watch=false --coverage)

echo "== Verificación completa: correcta"
