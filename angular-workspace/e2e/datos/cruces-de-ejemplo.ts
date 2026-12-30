import type { CrucePropuesto, Pagina } from '../../projects/panel/src/app/core/api/contrato';
import { apiDelCorte7 } from './corte-de-ejemplo';

/**
 * Los dos cruces débiles del corte 7, **inventados**: el de la autorización distinta y el de otra candidata. El
 * primero tiene en el reporte otra cuenta por cobrar con su lote y su voucher, de otra autorización y otro valor: no es
 * candidata en ningún nivel (AP-312).
 */
const CRUCE_DE_LA_AUTORIZACION: CrucePropuesto = {
  matchId: 41,
  estado: 'PROPUESTO',
  regla: 'vale-cxc-por-fecha',
  vale: {
    transaccionId: 502,
    liquidacion: '52079069',
    lote: '884644',
    voucher: '596700',
    autorizacion: '675782',
    fecha: '2026-11-12',
    valor: '243.41',
  },
  cuentaPorCobrar: {
    partidaId: 901,
    lote: '00884644',
    voucher: '00596700',
    autorizacion: '675728',
    fecha: '2026-11-12',
    valor: '243.41',
    asiento: 'AS-SINT-00031',
    perfil: 'TARJETAS SINTETICO',
  },
  noCoinciden: ['autorizacion'],
  candidatasAlternas: 0,
  porImporte: false,
  otrasDelLoteYVoucher: [
    {
      partidaId: 907,
      asiento: 'AS-SINT-00047',
      lote: '00884644',
      voucher: '00596700',
      autorizacion: '402215',
      fecha: '2026-11-12',
      valor: '121.70',
      perfil: 'TARJETAS SINTETICO',
      noCoinciden: ['autorizacion', 'valor'],
      cruzadaConOtroVale: false,
    },
  ],
  observacion: null,
};

export const CRUCES_DEL_CORTE_7: Pagina<CrucePropuesto> = {
  content: [
    CRUCE_DE_LA_AUTORIZACION,
    {
      ...CRUCE_DE_LA_AUTORIZACION,
      matchId: 42,
      vale: { ...CRUCE_DE_LA_AUTORIZACION.vale, transaccionId: 510, voucher: '601188', autorizacion: '119024', valor: '48.00' },
      cuentaPorCobrar: {
        ...CRUCE_DE_LA_AUTORIZACION.cuentaPorCobrar,
        partidaId: 902,
        voucher: '00601188',
        autorizacion: '119042',
        fecha: '2026-11-13',
        valor: '48.00',
        asiento: 'AS-SINT-00032',
      },
      noCoinciden: ['autorizacion', 'fecha'],
      candidatasAlternas: 1,
      otrasDelLoteYVoucher: [],
    },
  ],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

/** Lo que pide el panel al abrir los cruces por confirmar del corte 7. */
export function apiDeLosCruces7() {
  return { ...apiDelCorte7(), 'GET /cortes/7/matches-debiles': CRUCES_DEL_CORTE_7 };
}
