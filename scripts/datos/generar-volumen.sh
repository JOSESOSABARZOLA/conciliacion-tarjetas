#!/usr/bin/env bash
# Genera los archivos sintéticos de las pruebas de volumen (PROMPT 22.2; AP-335). Todo lo que escribe es inventado:
# ningún dato real ni personal. Solo escribe en disco; no toca ninguna base de datos. Nunca se ejecuta en la
# integración continua.
set -euo pipefail

uso() {
  cat <<'TEXTO'
Uso: scripts/datos/generar-volumen.sh [--salida CARPETA] [--escenario NOMBRE|todos] [--filas N] [--corte AAAA-MM-DD]
                                      [--semilla N] [--limite-filas N] [--tamano-maximo BYTES]

Escribe en CARPETA/<escenario>-<filas>/ (por omisión ./volumen-local):
  entrega-volumen-<corte>.zip      los tres Excel de Diners, con el múltiplo de 3.000 vales más cercano por debajo
  reporte-bc-volumen-<corte>.xlsx  el reporte de cuentas por cobrar con N filas de datos, más la cabecera
  manifiesto.md                    qué trae, qué se espera según la regla citada y el tamaño de cada archivo

  --escenario      VALIDO (por omisión), REPETIDAS, DESCUADRADO, SIN_COLUMNA, EN_EL_LIMITE, SOBRE_EL_LIMITE o todos
  --filas          filas de datos del reporte, 3.000 como mínimo; por omisión 10.000. Los del límite usan --limite-filas
  --limite-filas   el límite de filas por hoja de la aplicación, con la cabecera; por omisión el de .env.example
  --tamano-maximo  el tamaño máximo de un archivo de la aplicación; por omisión el de .env.example
  --corte          un martes (DIN-01); por omisión, el último martes en Ecuador
  --semilla        por omisión 1. Con los mismos argumentos salen los mismos vales y partidas

Ejemplo, los cuatro tamaños del plan de volumen (12-PLAN-PRUEBAS-VOLUMEN.md):
  for n in 10000 25000 50000 100000; do scripts/datos/generar-volumen.sh --escenario VALIDO --filas "$n"; done
Necesita Java 21 y Maven 3.9 (docs/desarrollo/puesta-en-marcha.md).
TEXTO
}

salida=./volumen-local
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
    --escenario | --filas | --corte | --semilla | --limite-filas | --tamano-maximo)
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
  com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen --config config --salida "$salida" "${argumentos[@]}"
