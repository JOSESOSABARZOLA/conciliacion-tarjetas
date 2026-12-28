import type { MontosDeCorrida } from '../../core/api/contrato';
import type { TonoDeSegmento } from '../barra-de-composicion/barra-de-composicion';
import { estadoLegible } from './catalogo-de-estados';

/** El nombre de un término: el del estado del vale que cuenta (EST-02), del catálogo, como en la lista de vales (F12). */
export const delVale = (codigo: string): string => estadoLegible('voucher', codigo).etiqueta;

/** No son vales: líneas del archivo que se guardan, pero no suman (VF-08). */
export const EXCLUIDOS = 'Registros excluidos';

/**
 * Los términos de la ecuación de control, en el orden en que se muestran, con el color de su segmento y el estado del
 * vale que cuentan (EST-02), para llevar a sus vales; los excluidos no son vales y no llevan a ninguna lista. Son los
 * mismos en General y en el resultado de una corrida (M13).
 */
export const TERMINOS_DE_LA_ECUACION: readonly (readonly [keyof MontosDeCorrida, string, TonoDeSegmento, string | null])[] = [
  ['conciliadas', delVale('CONCILIADA'), 'exito', 'CONCILIADA'],
  ['pendientesLegitimas', delVale('PENDIENTE_LEGITIMA'), 'neutro', 'PENDIENTE_LEGITIMA'],
  ['esperandoBanco', delVale('NORMALIZADA'), 'informacion', 'NORMALIZADA'],
  ['propuestasDebiles', delVale('PROPUESTA_DEBIL'), 'advertencia', 'PROPUESTA_DEBIL'],
  ['erroresAbiertos', delVale('NO_CUADRADA'), 'peligro', 'NO_CUADRADA'],
  ['sobrantes', delVale('SOBRANTE'), 'advertencia', 'SOBRANTE'],
  ['excluidos', EXCLUIDOS, 'neutro', null],
  ['rechazadas', delVale('RECHAZADA'), 'neutro', 'RECHAZADA'],
];

/** «1 vale», «19 vales». */
export function enVales(conteo: number): string {
  return conteo === 1 ? '1 vale' : `${conteo} vales`;
}
