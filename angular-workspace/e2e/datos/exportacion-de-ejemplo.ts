import type {
  Exportacion,
  OpcionesDeExportacion,
  VistaPreviaDeExportacion,
} from '../../projects/panel/src/app/core/api/contrato';
import { CORTE_7 } from './corte-de-ejemplo';
import { ANALISTA, BANCOS } from './semana-de-ejemplo';

/** El archivo para el ERP del corte 7: datos **sintéticos e inventados**. */
export const OPCIONES_DEL_CORTE_7: OpcionesDeExportacion = {
  plantillas: [{ plantilla: 'CXC', lineas: 5, total: '668.47' }],
  erroresPendientes: 4,
  debilesPendientes: 2,
};

export const VISTA_PREVIA_DEL_CORTE_7: VistaPreviaDeExportacion = {
  validaciones: [
    { regla: 'CORRIDA_CUADRA', ok: true, detalle: 'La ecuación de control cuadra', lineasInvalidas: [] },
    { regla: 'LINEAS_COMPLETAS', ok: true, detalle: 'Cada línea tiene cuenta, valor y documento', lineasInvalidas: [] },
  ],
  control: { banco: '4910.44', cxc: '668.47', erroresMasSobrantes: '4241.97', diferenciasAceptadas: '0.00', cuadra: true },
  preview: [
    {
      plantilla: 'CXC',
      lineas: [
        { nroLinea: 1, campos: { Cuenta: 'CLI-TARJ-A', Documento: 'AS-00001', Descripcion: 'LIQ-A 884644 979018', Valor: '-377.70' } },
        { nroLinea: 2, campos: { Cuenta: 'CLI-TARJ-A', Documento: 'AS-00002', Descripcion: 'LIQ-A 884644 552310', Valor: '-52.08' } },
        { nroLinea: 3, campos: { Cuenta: 'CLI-TARJ-A', Documento: 'AS-00003', Descripcion: 'LIQ-A 884644 820436', Valor: '-84.29' } },
      ],
    },
  ],
};

const exportacion = (parcial: Partial<Exportacion> & Pick<Exportacion, 'id' | 'nombre' | 'estado'>): Exportacion => ({
  grupoExport: '00000000-0000-4000-8000-0000000000' + String(parcial.id),
  corteId: 7,
  plantilla: 'CXC',
  fechaContable: '2026-11-30',
  totalLineas: 5,
  totalValor: '668.47',
  hash: '9f2c41d7a0b3' + '0'.repeat(48) + 'e81c',
  generadaAt: '2026-11-30T15:00:00-05:00',
  numeroDocumentoErp: null,
  contabilizadoAt: null,
  errorDetalle: null,
  ...parcial,
});

export const EXPORTACIONES_DEL_CORTE_7: Exportacion[] = [
  exportacion({ id: 23, nombre: 'cxc-liquidador-a-20261130-2.csv', estado: 'GENERADA' }),
  exportacion({
    id: 22,
    nombre: 'cxc-liquidador-a-20261130-1.csv',
    estado: 'CONTABILIZADA',
    numeroDocumentoErp: 'DOC-PRUEBA-1',
    contabilizadoAt: '2026-11-30T17:00:00-05:00',
  }),
  exportacion({
    id: 21,
    nombre: 'cxc-liquidador-a-20261129-1.csv',
    estado: 'FALLIDA',
    errorDetalle: 'El ERP rechazó la línea 7: la cuenta no existe.',
  }),
];

/** Lo que pide la pantalla; el marco pide el corte y los liquidadores para su contexto. */
export function apiDeLaExportacion7() {
  return {
    'GET /me': ANALISTA,
    'GET /bancos': BANCOS,
    'GET /cortes/7': CORTE_7,
    'GET /cortes/7/exportacion/opciones': OPCIONES_DEL_CORTE_7,
    'GET /exportaciones': EXPORTACIONES_DEL_CORTE_7,
    'POST /exportaciones/previsualizar': VISTA_PREVIA_DEL_CORTE_7,
  };
}
