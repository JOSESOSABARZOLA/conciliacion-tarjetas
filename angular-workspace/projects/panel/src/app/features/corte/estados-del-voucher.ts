import { estadoLegible } from '../../shared/estado/catalogo-de-estados';

/** Los estados del voucher (EST-02) en el orden del filtro; el nombre sale del catálogo único (CUI-22). */
const CODIGOS = [
  'CONCILIADA',
  'PENDIENTE_LEGITIMA',
  'NO_CUADRADA',
  'PROPUESTA_DEBIL',
  'SOBRANTE',
  'RECHAZADA',
  'NORMALIZADA',
  'EXPORTADA',
  'CONTABILIZADA',
  'ANULADA',
];

export const ESTADOS_DEL_VOUCHER: { codigo: string; nombre: string }[] = CODIGOS.map((codigo) => ({
  codigo,
  nombre: estadoLegible('voucher', codigo).etiqueta,
}));

export function nombreDelEstado(codigo: string): string {
  return estadoLegible('voucher', codigo).etiqueta;
}
