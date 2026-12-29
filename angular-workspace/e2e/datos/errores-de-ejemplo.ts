import type {
  ErrorDeConciliacion,
  Pagina,
  RastroDeError,
  ResumenDeErrores,
} from '../../projects/panel/src/app/core/api/contrato';
import { apiDelCorte7 } from './corte-de-ejemplo';

/** Los cuatro errores abiertos del corte 7, **inventados**: USD 1.336,46 en dos motivos, como los daría el backend. */
export const RESUMEN_DE_ERRORES_7: ResumenDeErrores = {
  pendientes: 4,
  resueltos: 1,
  porMotivo: [
    {
      motivo: 'SIN_REGISTRO',
      etiqueta: 'Sin registro contable',
      cantidad: 3,
      monto: '1041.06',
      accionSugerida: 'Pida a caja el registro que falta, cargue el reporte nuevo y reprocese los pendientes',
      causas: [
        { causa: 'VALOR_DISTINTO', etiqueta: 'Valor distinto en el ERP', cantidad: 1 },
        { causa: 'SIN_REGISTRO_AX', etiqueta: 'Sin registro en el ERP', cantidad: 2 },
      ],
    },
    {
      motivo: 'DIFERENCIA_VALOR',
      etiqueta: 'Valor distinto en el ERP',
      cantidad: 1,
      monto: '295.40',
      accionSugerida: 'Compare el valor del vale con el de la cuenta por cobrar y corrija en el ERP',
      causas: [],
    },
  ],
};

const error = (
  id: number,
  transaccionId: number,
  voucher: string,
  valorBanco: string,
  motivo: string,
  porQue: string,
  cambios: Partial<ErrorDeConciliacion> = {},
): ErrorDeConciliacion => ({
  id,
  transaccionId,
  voucher,
  lote: '884644',
  autorizacion: `A${id}00${id}`,
  valorBanco,
  valorAx: null,
  diferencia: null,
  valorParecido: null,
  diferenciaParecida: null,
  motivo,
  causa: motivo === 'SIN_REGISTRO' ? 'SIN_REGISTRO_AX' : null,
  diagnostico: { quePaso: 'No hay cuenta por cobrar con esas llaves', porQue, queHacer: 'Pida a caja el registro que falta' },
  accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION'],
  estado: 'ABIERTO',
  corridaResolucionId: null,
  asignadoA: null,
  ...cambios,
});

export const ERRORES_DEL_CORTE_7: Pagina<ErrorDeConciliacion> = {
  content: [
    error(1, 503, '916583', '192.73', 'SIN_REGISTRO', 'Valor distinto en el ERP', {
      causa: 'VALOR_DISTINTO',
      valorParecido: '197.23',
      diferenciaParecida: '-4.50',
      diagnostico: {
        quePaso: 'El ERP tiene el mismo lote y vale por 197.23 (asiento AS-SINT-00090). El vale es de 192.73.',
        porQue: 'Valor distinto en el ERP',
        queHacer: 'Compare el importe de los dos registros',
      },
    }),
    error(2, 504, '865875', '458.93', 'SIN_REGISTRO', 'Sin registro contable'),
    error(3, 508, '312200', '389.40', 'SIN_REGISTRO', 'Sin registro contable', {
      estado: 'EN_INVESTIGACION',
      asignadoA: { id: 1, nombre: 'Ana Analista' },
    }),
    error(4, 509, '771045', '295.40', 'DIFERENCIA_VALOR', 'Valor distinto en el ERP', {
      valorAx: '259.40',
      diferencia: '36.00',
      diagnostico: {
        quePaso: 'La cuenta por cobrar tiene otro valor',
        porQue: 'Valor distinto en el ERP',
        queHacer: 'Compare los dos valores',
      },
    }),
  ],
  page: 0,
  size: 50,
  totalElements: 4,
  totalPages: 1,
};

export const RASTRO_DEL_ERROR_1: RastroDeError = {
  error: {
    errorId: 1,
    estado: 'ABIERTO',
    motivo: 'SIN_REGISTRO',
    etiqueta: 'Valor distinto en el ERP',
    quePaso: 'El ERP tiene el mismo lote y vale por 197.23 (asiento AS-SINT-00090). El vale es de 192.73.',
    queHacer: 'Compare el importe de los dos registros',
    abiertoAt: '2026-12-01T23:50:31Z',
    corridaId: 13,
    intentosReproceso: 1,
  },
  origen: {
    transaccionId: 503,
    archivo: { archivoId: 3, nombre: 'LIQ-SINT-A-1117.XLS', recibidoAt: '2026-11-18T14:00:00Z', origen: 'CARGA_MANUAL' },
    entrega: null,
    fila: 12,
    liquidacion: '52079069',
    recibido: [
      { columna: 'LOTE', campo: 'lote', valor: '884644' },
      { columna: 'VOUCHER', campo: 'voucher', valor: '916583' },
      { columna: 'AUTORIZ', campo: 'autorizacion', valor: 'A100' },
      { columna: 'VALOR', campo: 'valor_total', valor: '192.73' },
    ],
  },
  busqueda: {
    corridaId: 15,
    packVersion: '0.20.0',
    reporteAx: { archivoId: 4, nombre: 'reporte-erp-sintetico.xlsx', recibidoAt: '2026-11-30T14:30:00Z', origen: 'CARGA_MANUAL' },
    niveles: [
      { nivel: 'vale-cxc', llaves: ['lote', 'voucher', 'autorizacion'], conConfirmacion: false },
      { nivel: 'vale-cxc-por-fecha', llaves: ['lote', 'voucher', 'valor_total', 'fecha_vale'], conConfirmacion: true },
    ],
  },
  comparacion: {
    causa: 'VALOR_DISTINTO',
    vale: { lote: '884644', voucher: '916583', autorizacion: 'A100', fecha: '2026-11-14', valor: '192.73' },
    cuentas: [
      {
        partidaId: 90,
        asiento: 'AS-SINT-00090',
        lote: '884644',
        voucher: '916583',
        autorizacion: 'A1000',
        fecha: '2026-11-14',
        valor: '197.23',
        perfil: 'TARJETAS SINTETICO',
        noCoinciden: ['autorizacion', 'valor'],
        cruzadaConOtroVale: false,
      },
    ],
  },
  candidatas: [],
  parecidas: [
    {
      partidaId: 90,
      asiento: 'AS-SINT-00090',
      lote: '884644',
      voucher: '916583',
      autorizacion: 'A1000',
      fecha: '2026-11-14',
      valor: '197.23',
      perfil: 'TARJETAS SINTETICO',
      noCoinciden: ['autorizacion', 'valor'],
      cruzadaConOtroVale: false,
    },
  ],
  historia: [
    { fecha: '2026-12-01T23:50:31Z', quien: null, accion: 'Abierto por la corrida 13', detalle: null },
    { fecha: '2026-12-02T15:20:05Z', quien: null, accion: 'Sigue abierto tras el reproceso 15', detalle: null },
  ],
};

/** Lo que pide el panel al abrir los errores del corte 7 y el rastro del primero. */
export function apiDeLosErrores7() {
  return {
    ...apiDelCorte7(),
    'GET /cortes/7/errores/resumen': RESUMEN_DE_ERRORES_7,
    'GET /cortes/7/errores': ERRORES_DEL_CORTE_7,
    'GET /errores/1/rastro': RASTRO_DEL_ERROR_1,
  };
}
