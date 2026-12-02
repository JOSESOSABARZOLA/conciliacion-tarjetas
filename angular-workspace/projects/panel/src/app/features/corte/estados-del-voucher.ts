/** El nombre de cada estado del voucher (EST-02), para mostrarlo; el filtro manda el código. */
export const ESTADOS_DEL_VOUCHER: { codigo: string; nombre: string }[] = [
  { codigo: 'CONCILIADA', nombre: 'Conciliado' },
  { codigo: 'PENDIENTE_LEGITIMA', nombre: 'Pendiente legítimo' },
  { codigo: 'NO_CUADRADA', nombre: 'Error' },
  { codigo: 'PROPUESTA_DEBIL', nombre: 'Débil por confirmar' },
  { codigo: 'SOBRANTE', nombre: 'Sobrante' },
  { codigo: 'RECHAZADA', nombre: 'Rechazado por el liquidador' },
  { codigo: 'NORMALIZADA', nombre: 'Leído, sin conciliar' },
  { codigo: 'EXPORTADA', nombre: 'Exportado' },
  { codigo: 'CONTABILIZADA', nombre: 'Contabilizado' },
  { codigo: 'ANULADA', nombre: 'Anulado' },
];

export function nombreDelEstado(codigo: string): string {
  return ESTADOS_DEL_VOUCHER.find((estado) => estado.codigo === codigo)?.nombre ?? codigo;
}
