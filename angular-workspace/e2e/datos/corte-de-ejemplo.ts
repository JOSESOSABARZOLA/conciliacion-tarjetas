import type { Corrida, CorteDetalle, Pagina, Progreso, TransaccionDelCorte } from '../../projects/panel/src/app/core/api/contrato';
import { apiDelTablero } from './semana-de-ejemplo';

/**
 * El corte 7 del liquidador A, el del prototipo: 19 vales **inventados** por USD 4.910,44, conciliados tras un
 * reproceso. Los totales son los que daría el backend; las pruebas comprueban que el panel los muestra tal cual.
 */
export const CORTE_7: CorteDetalle = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-11',
  fechaHasta: '2026-11-17',
  valesDesde: '2026-11-12',
  valesHasta: '2026-11-16',
  estado: 'ABIERTO',
  estadoCorte: 'ABIERTO',
  transitoria: null,
  numeroDiarioAx: [],
  liquidaciones: [
    { numeroLiquidacion: '52079069', fechaCorte: '2026-11-12' },
    { numeroLiquidacion: '80466992', fechaCorte: '2026-11-13' },
    { numeroLiquidacion: '84639822', fechaCorte: '2026-11-15' },
    { numeroLiquidacion: '20700846', fechaCorte: '2026-11-16' },
    { numeroLiquidacion: '31155720', fechaCorte: '2026-11-17' },
  ],
  checklistCierre: {
    erroresAbiertos: 4,
    debilesPendientes: 2,
    sobrantesSinExportar: 0,
    exportacionesContabilizadas: false,
    transitoriaCero: null,
    valesEsperandoBanco: 7,
  },
  etapas: {
    preparada: true,
    bancoListo: true,
    liquidacionesPorDecidir: 0,
    liquidacionesPorRevisar: 1,
    conciliada: true,
    valesEsperandoBanco: 7,
  },
  archivosRechazados: [],
  corridas: [
    {
      id: 15,
      bancoId: 1,
      corteId: 7,
      tipo: 'REPROCESO_ERRORES',
      estado: 'COMPLETADA',
      iniciadaAt: '2026-12-02T10:19:40-05:00',
      finalizadaAt: '2026-12-02T10:20:05-05:00',
      cuadra: true,
      pctCruce: '26.32',
    },
    {
      id: 13,
      bancoId: 1,
      corteId: 7,
      tipo: 'CONCILIACION',
      estado: 'COMPLETADA',
      iniciadaAt: '2026-12-01T18:50:00-05:00',
      finalizadaAt: '2026-12-01T18:50:31-05:00',
      cuadra: true,
      pctCruce: '26.32',
    },
    {
      id: 12,
      bancoId: 1,
      corteId: 7,
      tipo: 'PREPARACION',
      estado: 'COMPLETADA',
      iniciadaAt: '2026-12-01T18:35:00-05:00',
      finalizadaAt: '2026-12-01T18:35:12-05:00',
      cuadra: true,
      pctCruce: null,
    },
  ],
};

export const CORRIDA_15: Corrida = {
  id: 15,
  tipo: 'REPROCESO_ERRORES',
  estado: 'COMPLETADA',
  packVersion: '0.20.0',
  gitCommit: 'a1b2c3d',
  iniciadaAt: '2026-12-02T10:19:40-05:00',
  finalizadaAt: '2026-12-02T10:20:05-05:00',
  resultados: {
    conciliadas: 5,
    pendientesLegitimas: 0,
    erroresAbiertos: 4,
    sobrantes: 0,
    excluidos: 0,
    rechazadas: 1,
    propuestasDebiles: 2,
    esperandoBanco: 7,
    totalRegistros: 19,
    totalMonto: '4910.44',
    diferencia: { conteo: 0, monto: '0.00' },
    avisos: [],
    ecuacionOk: true,
  },
  montos: {
    conciliadas: '668.47',
    pendientesLegitimas: '0.00',
    erroresAbiertos: '1336.46',
    sobrantes: '0.00',
    excluidos: '0.00',
    rechazadas: '239.10',
    propuestasDebiles: '291.41',
    esperandoBanco: '2375.00',
  },
  pctCruce: '26.32',
  desglose: { comision: '220.97', iva: '0.00', renta: '0.00' },
  insumos: [],
};

const vale = (
  transaccionId: number,
  voucher: string,
  lote: string,
  autorizacion: string,
  liquidacion: string,
  marca: string,
  valorBruto: string,
  comision: string,
  estado: string,
  numeroDiarioAx: string | null = null,
): TransaccionDelCorte => ({
  transaccionId,
  voucher,
  lote,
  autorizacion,
  liquidacion,
  marca,
  valorBruto,
  comision,
  estado,
  numeroDiarioAx,
});

export const VOUCHERS_DEL_CORTE_7: Pagina<TransaccionDelCorte> = {
  content: [
    vale(501, '979018', '884644', '492642', '52079069', 'Marca propia', '377.70', '17.00', 'CONCILIADA', 'AS-00001'),
    vale(502, '596700', '884644', '675782', '52079069', 'Marca propia', '243.41', '10.95', 'PROPUESTA_DEBIL'),
    vale(503, '916583', '884644', '783591', '52079069', 'Marca propia', '192.73', '8.67', 'NO_CUADRADA'),
    vale(504, '865875', '884644', '365393', '52079069', 'Marca propia', '458.93', '20.65', 'NO_CUADRADA'),
    vale(505, '846873', '784477', '551521', '80466992', 'Discover', '239.10', '10.76', 'RECHAZADA'),
    vale(506, '851649', '740774', '102985', '84639822', 'Visa', '96.95', '4.36', 'NORMALIZADA'),
    vale(507, '450400', '265929', '505646', '20700846', 'Mastercard', '118.02', '5.31', 'NORMALIZADA'),
  ],
  page: 0,
  size: 50,
  totalElements: 7,
  totalPages: 1,
};

/** Lo que pide el panel al abrir el corte 7. */
export function apiDelCorte7() {
  return {
    ...apiDelTablero(),
    'GET /cortes/7': CORTE_7,
    'GET /corridas/15': CORRIDA_15,
    'GET /cortes/7/transacciones': VOUCHERS_DEL_CORTE_7,
  };
}

/**
 * La preparación del corte 7 (corrida 12), también **inventada**: los 19 vales, el rechazado por el liquidador y los
 * demás esperando al banco, sin cruzar todavía con las cuentas por cobrar.
 */
const PREPARACION_12: Corrida = {
  ...CORRIDA_15,
  id: 12,
  tipo: 'PREPARACION',
  iniciadaAt: '2026-12-01T18:35:00-05:00',
  finalizadaAt: '2026-12-01T18:35:12-05:00',
  resultados: {
    ...CORRIDA_15.resultados!,
    conciliadas: 0,
    erroresAbiertos: 0,
    propuestasDebiles: 0,
    esperandoBanco: 18,
  },
  montos: {
    ...CORRIDA_15.montos!,
    conciliadas: '0.00',
    erroresAbiertos: '0.00',
    propuestasDebiles: '0.00',
    esperandoBanco: '4671.34',
  },
  pctCruce: null,
};

/** En qué etapa está el corte 7 (AP-325): la 1 sin preparar, la 4 como está en `CORTE_7`, o cerrado. */
export type EtapaDelCorte7 = 1 | 2 | 3 | 4 | 'cerrado';

const SIN_PENDIENTES: CorteDetalle['checklistCierre'] = {
  erroresAbiertos: 0,
  debilesPendientes: 0,
  sobrantesSinExportar: 0,
  exportacionesContabilizadas: false,
  transitoriaCero: null,
  valesEsperandoBanco: 0,
};

const CORTE_7_EN_LA_ETAPA: Record<EtapaDelCorte7, CorteDetalle> = {
  1: {
    ...CORTE_7,
    checklistCierre: SIN_PENDIENTES,
    etapas: { preparada: false, bancoListo: false, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 0 },
    corridas: [],
  },
  2: {
    ...CORTE_7,
    checklistCierre: { ...SIN_PENDIENTES, valesEsperandoBanco: 18 },
    etapas: { preparada: true, bancoListo: false, liquidacionesPorDecidir: 2, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 18 },
    corridas: [CORTE_7.corridas[2]],
  },
  3: {
    ...CORTE_7,
    checklistCierre: SIN_PENDIENTES,
    etapas: { preparada: true, bancoListo: true, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 0 },
    corridas: [CORTE_7.corridas[2]],
  },
  4: CORTE_7,
  cerrado: {
    ...CORTE_7,
    estado: 'CERRADO',
    estadoCorte: 'CERRADO',
    checklistCierre: { ...SIN_PENDIENTES, exportacionesContabilizadas: true, transitoriaCero: true },
    etapas: { ...CORTE_7.etapas, liquidacionesPorRevisar: 0, valesEsperandoBanco: 0 },
  },
};

/** Lo que pide el panel al abrir el corte 7 en una etapa: el mismo corte, con sus etapas y sus corridas. */
export function apiDelCorte7EnLaEtapa(etapa: EtapaDelCorte7) {
  return { ...apiDelCorte7(), 'GET /cortes/7': CORTE_7_EN_LA_ETAPA[etapa], 'GET /corridas/12': PREPARACION_12 };
}

/**
 * El corte 7 preparado, con su conciliación (corrida 16, **inventada**) esperando su turno porque ya corren todas las
 * que se permiten a la vez (AP-391): el backend dice su posición y cuántas corren.
 */
export function apiDelCorte7EnCola() {
  const corte: CorteDetalle = {
    ...CORTE_7_EN_LA_ETAPA[3],
    corridas: [
      { ...CORTE_7.corridas[1], id: 16, estado: 'EN_EJECUCION', iniciadaAt: '2026-12-16T15:00:00-05:00', finalizadaAt: null, cuadra: null, pctCruce: null },
      CORTE_7.corridas[2],
    ],
  };
  const progreso: Progreso = {
    corridaId: 16,
    estado: 'EN_EJECUCION',
    paso: 'PREPARAR',
    pasoEtiqueta: 'Preparar',
    procesados: 0,
    total: 0,
    porcentaje: 0,
    etaSegundos: null,
    iniciadaAt: '2026-12-16T15:00:00-05:00',
    actualizadoAt: '2026-12-16T15:00:00-05:00',
    error: null,
    enCola: true,
    posicionEnCola: 3,
    corriendo: 7,
  };
  return { ...apiDelCorte7EnLaEtapa(3), 'GET /cortes/7': corte, 'GET /corridas/16/progreso': progreso };
}
