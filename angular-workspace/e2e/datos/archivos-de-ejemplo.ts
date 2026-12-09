import type { ArchivoRecibido, FilasObservadas, Pagina } from '../../projects/panel/src/app/core/api/contrato';
import { ANALISTA, BANCOS } from './semana-de-ejemplo';

/** Los archivos recibidos de la semana de ejemplo: nombres, huellas y cifras **sintéticos e inventados**. */
const archivo = (parcial: Partial<ArchivoRecibido> & Pick<ArchivoRecibido, 'id' | 'nombreOriginal'>): ArchivoRecibido => ({
  bancoId: 1,
  bankPackId: 1,
  tipo: 'LIQUIDACION',
  origen: 'CARGA_MANUAL',
  descargaRpaId: null,
  hashSha256: '0'.repeat(63) + String(parcial.id % 10),
  tamanoBytes: 18_432,
  archivoPadreId: null,
  estado: 'PROCESADO',
  errorDetalle: null,
  totalRegistros: null,
  totalMonto: null,
  recibidoAt: '2026-11-18T08:40:00-05:00',
  procesadoAt: '2026-11-18T08:40:03-05:00',
  cargadoPor: 'Ana Analista',
  corridaIds: [],
  ...parcial,
});

export const ARCHIVOS: Pagina<ArchivoRecibido> = {
  content: [
    archivo({ id: 31, nombreOriginal: 'liquidacion-liq-a-sintetica.xlsx', totalRegistros: 19, totalMonto: '9876.54', corridaIds: [12, 13, 15] }),
    archivo({
      id: 32,
      bancoId: null,
      bankPackId: 9,
      tipo: 'PARTIDAS_ABIERTAS_ERP',
      nombreOriginal: 'cuentas-por-cobrar-sinteticas.xlsx',
      totalRegistros: 212,
      totalMonto: '48210.33',
      recibidoAt: '2026-11-18T08:35:00-05:00',
      procesadoAt: '2026-11-18T08:35:04-05:00',
      corridaIds: [13, 15],
    }),
    archivo({
      id: 33,
      bancoId: 2,
      nombreOriginal: 'liquidacion-liq-b-sintetica.zip',
      estado: 'RECHAZADO',
      errorDetalle: 'La hoja de detalle no tiene la columna del número de voucher.',
      recibidoAt: '2026-11-17T17:20:00-05:00',
      procesadoAt: null,
    }),
    archivo({
      id: 34,
      bancoId: 3,
      nombreOriginal: 'liquidacion-liq-c-sintetica.xlsx',
      estado: 'DUPLICADO',
      recibidoAt: '2026-11-17T16:05:00-05:00',
      procesadoAt: null,
    }),
    archivo({
      id: 35,
      bancoId: 4,
      nombreOriginal: 'liquidacion-liq-d-sintetica.xlsx',
      totalRegistros: 41,
      totalMonto: '15320.10',
      recibidoAt: '2026-11-17T09:10:00-05:00',
      procesadoAt: '2026-11-17T09:10:06-05:00',
      corridaIds: [18],
    }),
  ],
  page: 0,
  size: 25,
  totalElements: 5,
  totalPages: 1,
};

export const FILAS_OBSERVADAS_31: FilasObservadas = {
  archivoId: 31,
  nombre: 'liquidacion-liq-a-sintetica.xlsx',
  estado: 'PROCESADO',
  motivoDelRechazo: null,
  total: 2,
  filas: [
    {
      fila: 22,
      tipo: 'OBSERVADA',
      motivo: 'Hay datos en una columna sin título en la cabecera',
      contenido: [
        { columna: 'VOUCHER', valor: '979031' },
        { columna: 'COLUMNA 33', valor: 'x' },
      ],
    },
    {
      fila: 23,
      tipo: 'APARTADA',
      motivo: 'Fila de subtotal del liquidador',
      contenido: [
        { columna: 'VOUCHER', valor: null },
        { columna: 'VALOR', valor: '9876.54' },
      ],
    },
  ],
};

/** Lo que piden la carga y la lista de archivos recibidos. */
export function apiDeLosArchivos() {
  return {
    'GET /me': ANALISTA,
    'GET /bancos': BANCOS,
    'GET /archivos': ARCHIVOS,
    'GET /archivos/31/filas-observadas': FILAS_OBSERVADAS_31,
  };
}
