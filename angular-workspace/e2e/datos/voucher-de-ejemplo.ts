import type { DetalleDeVoucher } from '../../projects/panel/src/app/core/api/contrato';
import { apiDelCorte7 } from './corte-de-ejemplo';

/** El vale 979018 del corte 7, **inventado**: conciliado con su cuenta por cobrar, con su comisión y su historia. */
export const VOUCHER_501: DetalleDeVoucher = {
  vale: {
    transaccionId: 501,
    corteId: 7,
    bancoId: 1,
    liquidacion: '52079069',
    lote: '884644',
    voucher: '979018',
    autorizacion: '492642',
    marca: 'Marca propia',
    fecha: '2026-11-12',
    valor: '377.70',
    estado: 'CONCILIADA',
    esRechazo: false,
  },
  origen: {
    transaccionId: 501,
    archivo: { archivoId: 3, nombre: 'LIQ-SINT-A-1117.XLS', recibidoAt: '2026-11-18T14:00:00Z', origen: 'CARGA_MANUAL' },
    entrega: null,
    fila: 4,
    liquidacion: '52079069',
    recibido: [
      { columna: 'LOTE', campo: 'lote', valor: '884644' },
      { columna: 'VOUCHER', campo: 'voucher', valor: '979018' },
      { columna: 'FECHA', campo: 'fecha_vale', valor: '20261112' },
      { columna: 'VALOR', campo: 'valor_total', valor: '377.70' },
    ],
  },
  cambios: [{ campo: 'fecha_vale', original: '20261112', transformado: '2026-11-12' }],
  cruce: {
    matchId: 30,
    tipo: 'EXACTO',
    estado: 'CONFIRMADO',
    regla: 'vale-cxc',
    corridaId: 13,
    cuentaPorCobrar: {
      partidaId: 880,
      lote: '00884644',
      voucher: '00979018',
      autorizacion: '492642',
      fecha: '2026-11-12',
      valor: '377.70',
      asiento: 'AS-SINT-00018',
      perfil: 'TARJETAS SINTETICO',
    },
    diferenciaValor: '0.00',
    confirmadoPor: null,
    confirmadoAt: null,
    llaves: ['lote', 'voucher', 'autorizacion'],
    noCoinciden: [],
    observacion: null,
  },
  calculos: [
    { concepto: 'COMISION', base: '377.70', tasa: '4.5000', valor: '17.00', regla: 'comision-sintetica', corridaId: 13, packVersion: '0.20.0' },
  ],
  error: null,
  sobrante: null,
  documentoDelErp: 'AS-00001',
  historia: [
    { fecha: '2026-11-18T14:00:00Z', quien: null, accion: 'Recibido', detalle: 'En el archivo LIQ-SINT-A-1117.XLS, fila 4' },
    { fecha: '2026-12-01T23:50:31Z', quien: null, accion: 'Conciliado por la corrida 13', detalle: 'Con el asiento AS-SINT-00018' },
  ],
};

/** Lo que pide el panel al abrir el detalle del vale 501 del corte 7. */
export function apiDelVoucher501() {
  return { ...apiDelCorte7(), 'GET /transacciones/501': VOUCHER_501 };
}
