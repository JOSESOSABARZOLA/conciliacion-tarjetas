#!/usr/bin/env bash
# Construye la imagen conciliacion-backend (DEC-075, AP-514) y la deja en un archivo para llevarla al servidor de
# VERIS con `docker load`. No la publica en ningún registro ni despliega nada (regla de Docker).
# Antes prueba y compila: `mvn -B verify` y `ng build --configuration production` (la imagen empaqueta lo ya probado).
set -euo pipefail

if [[ "${1:-}" == "--help" ]]; then
  cat <<'AYUDA'
Uso: scripts/empaquetado/construir-imagen.sh [--sin-pruebas]

Desde la raíz del repositorio, con el árbol limpio (sin cambios sin commit):
  1. mvn -B verify (o mvn -B package -DskipTests con --sin-pruebas, solo para ensayos locales)
  2. npm ci y ng build --configuration production en angular-workspace/
  3. docker build -f docker/backend/Dockerfile, con la etiqueta sha-<12 caracteres del commit>
  4. docker save a dist/imagen/conciliacion-backend_sha-<…>.tar.gz, con su suma SHA-256 al lado

Junto al archivo deja una copia de docker/compose.preproduccion.yaml y de docker/postgres/init/ para el servidor.
AYUDA
  exit 0
fi

raiz="$(git rev-parse --show-toplevel)"
cd "$raiz"

if [[ -n "$(git status --porcelain)" ]]; then
  echo "El árbol tiene cambios sin commit: la imagen debe salir de un commit exacto." >&2
  exit 1
fi

commit="$(git rev-parse HEAD)"
etiqueta="sha-${commit:0:12}"
version="$(git describe --tags --always)"
salida="dist/imagen"

if [[ "${1:-}" == "--sin-pruebas" ]]; then
  mvn -B package -DskipTests
else
  mvn -B verify
fi
(cd angular-workspace && npm ci && npx ng build --configuration production)

docker build \
  -f docker/backend/Dockerfile \
  --build-arg "REVISION=${commit}" \
  --build-arg "VERSION=${version}" \
  -t "conciliacion-backend:${etiqueta}" \
  .

mkdir -p "$salida"
archivo="${salida}/conciliacion-backend_${etiqueta}.tar.gz"
docker save "conciliacion-backend:${etiqueta}" | gzip > "$archivo"
(cd "$salida" && sha256sum "$(basename "$archivo")" > "$(basename "$archivo").sha256")
cp docker/compose.preproduccion.yaml "$salida/"
rm -rf "${salida}/postgres" && cp -r docker/postgres "${salida}/postgres"

echo "Imagen: conciliacion-backend:${etiqueta}"
echo "Archivo: ${archivo} ($(du -h "$archivo" | cut -f1))"
echo "En el servidor: docker load -i $(basename "$archivo") y CONCILIACION_IMAGEN_ETIQUETA=${etiqueta} en el .env"
