import type { Banco, Tablero, UsuarioActual } from '../../projects/panel/src/app/core/api/contrato';

/**
 * La semana de ejemplo de las pruebas de punta a punta: datos **sintéticos e inventados** (cinco liquidadores
 * genéricos, el corte 7 del liquidador A), los mismos del prototipo del panel. Ninguna cifra sale de un archivo real.
 */
export const ANALISTA: UsuarioActual = {
  id: 1,
  nombre: 'Ana Analista',
  email: 'ana@sintetico.invalid',
  rol: 'ANALISTA',
  bancosPreferidos: [],
};

export const AUDITOR: UsuarioActual = { ...ANALISTA, id: 3, nombre: 'Aurelio Auditor', email: 'aurelio@sintetico.invalid', rol: 'AUDITOR' };

const liquidador = (id: number, letra: string): Banco => ({
  id,
  codigo: `LIQ-${letra}`,
  nombre: `Liquidador ${letra}`,
  esAdquirente: true,
  esReceptor: false,
  marcas: [],
});

export const BANCOS: Banco[] = [
  liquidador(1, 'A'),
  liquidador(2, 'B'),
  liquidador(3, 'C'),
  liquidador(4, 'D'),
  liquidador(5, 'E'),
];

export const TABLERO: Tablero = {
  alertas: [],
  tarjetas: [
    {
      bancoId: 1,
      semaforo: 'AMARILLO',
      causaSemaforo: 'CON_ERRORES',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-11',
      fechaHasta: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      corteId: 7,
      pctCruce: '26.32',
      errores: 4,
      debiles: 2,
      sobrantes: 0,
      numeroDiarioAx: null,
      estadoCuenta: { liquidaciones: 5, conciliadas: 2, semaforo: { verde: 2, amarillo: 1, rojo: 1, gris: 1 } },
    },
    {
      bancoId: 2,
      semaforo: 'VERDE',
      causaSemaforo: null,
      estadoCorte: 'CONCILIADO_BANCO',
      fechaDesde: '2026-11-11',
      fechaHasta: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      corteId: 8,
      pctCruce: '100.00',
      errores: 0,
      debiles: 0,
      sobrantes: 0,
      numeroDiarioAx: 'DIA-000418',
      estadoCuenta: { liquidaciones: 4, conciliadas: 4, semaforo: { verde: 4, amarillo: 0, rojo: 0, gris: 0 } },
    },
    {
      bancoId: 3,
      semaforo: 'AMARILLO',
      causaSemaforo: 'CON_ERRORES',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-11',
      fechaHasta: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      corteId: 9,
      pctCruce: '96.20',
      errores: 3,
      debiles: 2,
      sobrantes: 1,
      numeroDiarioAx: null,
      estadoCuenta: { liquidaciones: 6, conciliadas: 5, semaforo: { verde: 5, amarillo: 1, rojo: 0, gris: 0 } },
    },
    {
      bancoId: 4,
      semaforo: 'ROJO',
      causaSemaforo: 'NO_CUADRA',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-11',
      fechaHasta: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      corteId: 10,
      pctCruce: '88.40',
      errores: 12,
      debiles: 0,
      sobrantes: 0,
      numeroDiarioAx: null,
      estadoCuenta: null,
    },
    {
      bancoId: 5,
      semaforo: 'AMARILLO',
      causaSemaforo: 'SIN_CORRIDA',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-11',
      fechaHasta: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      corteId: 11,
      pctCruce: null,
      errores: 0,
      debiles: 0,
      sobrantes: 0,
      numeroDiarioAx: null,
      estadoCuenta: null,
    },
  ],
  trabajoPendiente: [
    { tipo: 'ERRORES', bancoId: 4, corteId: 10, cantidad: 12 },
    { tipo: 'LIQUIDACIONES_POR_DECIDIR', bancoId: 1, corteId: 7, cantidad: 1 },
    { tipo: 'LIQUIDACIONES_SIN_PAGO', bancoId: 1, corteId: 7, cantidad: 1 },
    { tipo: 'ERRORES', bancoId: 1, corteId: 7, cantidad: 4 },
    { tipo: 'DEBILES', bancoId: 1, corteId: 7, cantidad: 2 },
    { tipo: 'LIQUIDACIONES_POR_DECIDIR', bancoId: 3, corteId: 9, cantidad: 1 },
    { tipo: 'ERRORES', bancoId: 3, corteId: 9, cantidad: 3 },
    { tipo: 'DEBILES', bancoId: 3, corteId: 9, cantidad: 2 },
  ],
};

/**
 * Los cortes de las tareas, con solo lo que el Resumen usa para nombrarlos por sus fechas y no por su número (UXA-28).
 * Una pantalla que necesita el corte completo lo pone después y lo reemplaza.
 */
const CORTES_DE_LAS_TAREAS = Object.fromEntries(
  [
    { corteId: 7, bancoId: 1 },
    { corteId: 9, bancoId: 3 },
    { corteId: 10, bancoId: 4 },
  ].map((corte) => [`GET /cortes/${corte.corteId}`, { ...corte, fechaDesde: '2026-11-11', fechaHasta: '2026-11-17', valesDesde: '2026-11-12', valesHasta: '2026-11-16' }]),
);

/** Lo que pide todo el panel al abrir el tablero con la sesión de `usuario`. */
export function apiDelTablero(usuario: UsuarioActual = ANALISTA) {
  return {
    ...CORTES_DE_LAS_TAREAS,
    'GET /me': usuario,
    'GET /bancos': BANCOS,
    'GET /dashboard': TABLERO,
  };
}
