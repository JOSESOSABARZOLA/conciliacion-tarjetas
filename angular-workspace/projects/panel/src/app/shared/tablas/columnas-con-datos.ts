/**
 * Qué columnas opcionales tienen algún dato en las filas que se ven (plan de la iteración 2, 1.11): una columna vacía
 * en todas las filas no se muestra, para no llenar la tabla de «—». Cada columna se describe con lo que se pinta en
 * ella; `null`, `undefined`, `''` y `false` no son un dato. Solo decide qué se muestra: no calcula nada del negocio.
 */
export function columnasConDatos<F, C extends string>(
  filas: readonly F[],
  columnas: Readonly<Record<C, (fila: F) => unknown>>,
): ReadonlySet<C> {
  const conDatos = new Set<C>();
  for (const columna of Object.keys(columnas) as C[]) {
    if (filas.some((fila) => tieneDato(columnas[columna](fila)))) {
      conDatos.add(columna);
    }
  }
  return conDatos;
}

function tieneDato(valor: unknown): boolean {
  return valor !== null && valor !== undefined && valor !== '' && valor !== false;
}
