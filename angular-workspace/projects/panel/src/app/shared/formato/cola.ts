/**
 * La corrida que espera su turno porque ya corren todas las que se permiten a la vez (AP-391; SCREEN_SPECIFICATIONS
 * SCR-006 y SCR-008): «En cola: posición 2. Corren 7 corridas». Los números son los del backend.
 */
export function enColaEnPalabras(
  posicion: number | null,
  corriendo: number | null,
): string {
  const lugar = posicion === null ? 'En cola' : `En cola: posición ${posicion}`;
  if (corriendo === null) {
    return lugar;
  }
  return `${lugar}. ${corriendo === 1 ? 'Corre 1 corrida' : `Corren ${corriendo} corridas`}`;
}
