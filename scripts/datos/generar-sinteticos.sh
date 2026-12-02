#!/usr/bin/env bash
# Genera los datos sintéticos de Diners para las pruebas funcionales (TSK-040; DEC-059). Todo lo que escribe es
# inventado: ningún dato real ni personal. Nunca se ejecuta en la integración continua (SH-05).
set -euo pipefail

uso() {
  cat <<'TEXTO'
Uso: scripts/datos/generar-sinteticos.sh [--salida CARPETA] [--corte AAAA-MM-DD] [--semilla N]

Escribe en CARPETA (por omisión ./sinteticos-local):
  recepcion/diners/entrega-sintetica-<corte>.zip              la entrega de la semana, como llega por el SFTP
  variantes/diners/entrega-sintetica-descuadrada-<corte>.zip  otra semana, con un bloque descuadrado en un centavo
  reporte-bc/reporte-bc-sintetico-<corte>.xlsx                las partidas abiertas de BC de la semana
  estado-cuenta/estado-cuenta-sintetico-<corte>.xlsx          el estado de cuenta del banco receptor de la semana
  casos-<corte>.md                                            cada caso y su resultado esperado

  --corte    un martes (DIN-01); por omisión, el último martes en Ecuador
  --semilla  por omisión 1. Con los mismos argumentos salen los mismos archivos, y lo que ya está igual no se toca

Para que la aplicación reciba la entrega: CONCILIACION_RECEPCION_CARPETA=<CARPETA>/recepcion
Necesita Java 21 y Maven 3.9 (docs/desarrollo/puesta-en-marcha.md).
TEXTO
}

salida=./sinteticos-local
argumentos=()
while [ $# -gt 0 ]; do
  case "$1" in
    -h | --help)
      uso
      exit 0
      ;;
    --salida)
      salida="${2:?falta la carpeta de --salida}"
      shift 2
      ;;
    --corte | --semilla)
      argumentos+=("$1" "${2:?falta el valor de $1}")
      shift 2
      ;;
    *)
      echo "Opción desconocida: $1" >&2
      uso >&2
      exit 2
      ;;
  esac
done

raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
mkdir -p "$salida"
salida="$(cd "$salida" && pwd)"
cd "$raiz"

clases="$(mktemp)"
trap 'rm -f "$clases"' EXIT

# El generador vive en las pruebas de conciliacion-api, fuera del ejecutable: se compilan y se toma su classpath
mvn -B -q -pl conciliacion-api -am test-compile dependency:build-classpath \
  -Dmdep.includeScope=test -Dmdep.outputFile="$clases"
java -cp "conciliacion-api/target/test-classes:conciliacion-api/target/classes:$(cat "$clases")" \
  com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos --config config --salida "$salida" "${argumentos[@]}"
