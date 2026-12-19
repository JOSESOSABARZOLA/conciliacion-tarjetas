import type { CorteDeBanco } from '../../projects/panel/src/app/core/api/contrato';
import { CORRIDA_15 } from './corte-de-ejemplo';
import { ANALISTA, BANCOS } from './semana-de-ejemplo';

/** Los cortes del liquidador A: datos **sintéticos e inventados**. */
export const CORTES_DEL_LIQUIDADOR_A: CorteDeBanco[] = [
  {
    corteId: 8,
    bancoId: 1,
    fechaDesde: '2026-11-18',
    fechaHasta: '2026-11-24',
    valesDesde: '2026-11-19',
    valesHasta: '2026-11-23',
    estado: 'ABIERTO',
    insumosPorConciliar: 2,
    ultimaCorridaId: null,
    ultimaCorridaEstado: null,
  },
  {
    corteId: 7,
    bancoId: 1,
    fechaDesde: '2026-11-11',
    fechaHasta: '2026-11-17',
    valesDesde: '2026-11-12',
    valesHasta: '2026-11-16',
    estado: 'ABIERTO',
    insumosPorConciliar: 0,
    ultimaCorridaId: 15,
    ultimaCorridaEstado: 'COMPLETADA',
  },
  {
    corteId: 6,
    bancoId: 1,
    fechaDesde: '2026-11-04',
    fechaHasta: '2026-11-10',
    valesDesde: '2026-11-05',
    valesHasta: '2026-11-09',
    estado: 'CERRADO',
    insumosPorConciliar: 0,
    ultimaCorridaId: 11,
    ultimaCorridaEstado: 'COMPLETADA',
  },
];

/** Lo que pide «Cortes y corridas» con el liquidador A elegido, y el resultado de la corrida 15. */
export function apiDeLosCortes() {
  return {
    'GET /me': ANALISTA,
    'GET /bancos': BANCOS,
    'GET /cortes': CORTES_DEL_LIQUIDADOR_A,
    'GET /corridas/15': { ...CORRIDA_15, insumos: [{ archivoId: 31, nombre: 'liquidacion-liq-a-sintetica.xlsx', tipo: 'LIQUIDACION', hash: 'ab'.repeat(32), recibidoAt: '2026-11-18T08:40:00-05:00' }] },
  };
}
