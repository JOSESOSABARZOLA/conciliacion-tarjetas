import type { Pagina, Sobrante } from '../../projects/panel/src/app/core/api/contrato';
import { apiDelCorte7 } from './corte-de-ejemplo';
import { ANALISTA } from './semana-de-ejemplo';

/** Los sobrantes del corte 7: datos **sintéticos e inventados**. */
export const SOBRANTES_DEL_CORTE_7: Pagina<Sobrante> = {
  content: [
    {
      id: 61,
      fecha: '2026-11-12',
      valor: '458.93',
      bancoLiquidador: 'Liquidador A',
      textoTransaccion: 'SOBRANTE LIQ-A 865875 884644',
      verificacion: { sinCruce: true, sinCuentaPorCobrar: true, sinPropuestaDebil: true },
      estado: 'REGISTRADO',
      numeroDiarioAx: null,
      transaccionId: 504,
      corteId: 7,
      estadoCorte: 'ABIERTO',
    },
    {
      id: 62,
      fecha: '2026-11-13',
      valor: '120.40',
      bancoLiquidador: 'Liquidador A',
      textoTransaccion: 'SOBRANTE LIQ-A 865901 884650',
      verificacion: { sinCruce: true, sinCuentaPorCobrar: false, sinPropuestaDebil: true },
      estado: 'REGISTRADO',
      numeroDiarioAx: null,
      transaccionId: 510,
      corteId: 7,
      estadoCorte: 'ABIERTO',
    },
    {
      id: 55,
      fecha: '2026-11-05',
      valor: '75.00',
      bancoLiquidador: 'Liquidador A',
      textoTransaccion: 'SOBRANTE LIQ-A 300112 870001',
      verificacion: { sinCruce: true, sinCuentaPorCobrar: true, sinPropuestaDebil: true },
      estado: 'EXPORTADO',
      numeroDiarioAx: 'DIA-000377',
      transaccionId: 511,
      corteId: 7,
      estadoCorte: 'ABIERTO',
    },
  ],
  page: 0,
  size: 50,
  totalElements: 3,
  totalPages: 1,
};

/** Con el corte 7 y los bancos: la pantalla los pide para su título (iteración 2, 1.6). */
export function apiDeLosSobrantes() {
  return {
    ...apiDelCorte7(),
    'GET /me': ANALISTA,
    'GET /sobrantes': SOBRANTES_DEL_CORTE_7,
  };
}
