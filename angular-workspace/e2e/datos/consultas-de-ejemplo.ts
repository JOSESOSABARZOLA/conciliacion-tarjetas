import type {
  DiferenciaDeReglas,
  ElementoDelHistorico,
  Exportable,
  Pagina,
  ReglasDelLiquidador,
  VersionDeReglas,
} from '../../projects/panel/src/app/core/api/contrato';
import { CORTE_7 } from './corte-de-ejemplo';
import { ESTADO_DE_CUENTA_7 } from './estado-de-cuenta-de-ejemplo';
import { ANALISTA, BANCOS } from './semana-de-ejemplo';

/** Exportables, histórico y reglas de la semana de ejemplo: datos **sintéticos e inventados**. */
const pagina = <T>(contenido: T[]): Pagina<T> => ({
  content: contenido,
  page: 0,
  size: 50,
  totalElements: contenido.length,
  totalPages: 1,
});

export const EXPORTABLES_DEL_LIQUIDADOR_A: Pagina<Exportable> = pagina([
  {
    id: 71,
    tipo: 'CONCILIADO_PERIODO',
    bancoId: 1,
    periodo: '2026-11-11/2026-11-17',
    corridaId: 15,
    totalFilas: 19,
    hash: 'c'.repeat(64),
    generadoAt: '2026-12-02T11:00:00-05:00',
    generadoPor: 'Ana Analista',
  },
  {
    id: 70,
    tipo: 'ERRORES_NO_CRUZADOS',
    bancoId: 1,
    periodo: '2026-11-11/2026-11-17',
    corridaId: 15,
    totalFilas: 4,
    hash: 'd'.repeat(64),
    generadoAt: '2026-12-02T11:01:00-05:00',
    generadoPor: 'Ana Analista',
  },
]);

export const HISTORICO: Pagina<ElementoDelHistorico> = pagina([
  { tipo: 'CORRIDA', id: 15, bancoId: 1, corteId: 7, fecha: '2026-12-02', estado: 'COMPLETADA', resumen: 'Reproceso de errores: 19 vales, cuadra', depuradoAt: null },
  { tipo: 'ARCHIVO', id: 31, bancoId: 1, corteId: 7, fecha: '2026-11-18', estado: 'PROCESADO', resumen: 'liquidacion-liq-a-sintetica.xlsx · 19 registros', depuradoAt: null },
  { tipo: 'EXPORTACION', id: 22, bancoId: 1, corteId: 7, fecha: '2026-11-30', estado: 'CONTABILIZADA', resumen: 'cxc-liquidador-a-20261130-1.csv · 5 líneas', depuradoAt: null },
  { tipo: 'EXPORTABLE', id: 71, bancoId: 1, corteId: 7, fecha: '2026-12-02', estado: 'GENERADO', resumen: 'Lo conciliado del periodo · 19 filas', depuradoAt: null },
]);

export const VIGENTE: VersionDeReglas = {
  id: 12,
  ambito: 'LIQUIDADOR',
  bancoId: 1,
  packVersion: '0.20.0',
  gitCommit: 'a1b2c3d',
  desplegadoAt: '2026-11-28T09:00:00-05:00',
  vigente: true,
};
export const ANTERIOR: VersionDeReglas = { ...VIGENTE, id: 9, packVersion: '0.19.0', gitCommit: '9f8e7d6', desplegadoAt: '2026-11-14T09:00:00-05:00', vigente: false };

export const REGLAS_12: ReglasDelLiquidador = {
  ...VIGENTE,
  config: {
    ambito: 'LIQUIDADOR',
    archivos: {
      'bank.yaml': { liquidador: 'LIQ-A', corte: 'semanal' },
      'matching.yaml': { llaves: ['voucher', 'autorizacion'], tolerancia: '0.00' },
    },
  },
  parametrosEfectivos: [
    { clave: 'tolerancia_centavos', valor: 0, fuente: 'Ejemplo sintético', origen: 'PACK', versionId: null },
    { clave: 'dias_de_espera', valor: 3, fuente: 'Ejemplo sintético', origen: 'PACK', versionId: null },
  ],
};

export const DIFERENCIAS_12_9: DiferenciaDeReglas[] = [
  { archivo: 'matching.yaml', ruta: 'llaves', cambio: 'CAMBIADO', antes: ['voucher'], despues: ['voucher', 'autorizacion'] },
];

/** Lo que piden los reportes del corte 7, el histórico y las reglas del liquidador A. */
export function apiDeLasConsultas() {
  return {
    'GET /me': ANALISTA,
    'GET /bancos': BANCOS,
    'GET /cortes/7': CORTE_7,
    'GET /cortes/7/estado-cuenta': ESTADO_DE_CUENTA_7,
    'GET /exportables': EXPORTABLES_DEL_LIQUIDADOR_A,
    'GET /historico': HISTORICO,
    'GET /bank-packs': [VIGENTE, ANTERIOR],
    'GET /bank-packs/12': REGLAS_12,
    'GET /bank-packs/12/diff': DIFERENCIAS_12_9,
  };
}
