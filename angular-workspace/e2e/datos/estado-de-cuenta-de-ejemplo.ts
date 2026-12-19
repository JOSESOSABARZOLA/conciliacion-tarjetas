import type {
  EstadoDeCuenta,
  LiquidacionContraEstadoDeCuenta,
  MovimientoDeEstadoDeCuenta,
  SumasDeLiquidacion,
} from '../../projects/panel/src/app/core/api/contrato';
import { apiDelCorte7 } from './corte-de-ejemplo';

/**
 * El estado de cuenta del corte 7, **inventado**: cinco liquidaciones, dos conciliadas con el banco, una con dos
 * créditos posibles, una sin acreditación y una que se paga el mes siguiente. Los totales son los que daría el backend.
 */
const credito = (partidaId: number, fecha: string, monto: string, digitos: string | null): MovimientoDeEstadoDeCuenta => ({
  partidaId,
  fecha,
  monto,
  concepto: digitos ? `TRANSFERENCIA SINTETICA ${digitos}` : 'TRANSFERENCIA SINTETICA SIN LIQUIDACION',
  documento: `DOC-SINT-0${partidaId}`,
  liquidacion5d: digitos,
});

const sumas = (
  vales: number,
  totalVale: string,
  comision: string,
  valorPago: string,
  retencionIva: string,
  retencionRenta: string,
): SumasDeLiquidacion => ({ vales, totalVale, comision, valorPago, retencionIva, retencionRenta });

const base = {
  acreditacion: null,
  creditos: null,
  diferencia: null,
  cruceBancarioId: null,
  fechaPagoReal: null,
  fechaPago: null,
  origenFechaPago: null,
} satisfies Partial<LiquidacionContraEstadoDeCuenta>;

export const ESTADO_DE_CUENTA_7: EstadoDeCuenta = {
  resumen: {
    propuestas: 0,
    confirmadas: 2,
    rechazadas: 0,
    porCruzar: 0,
    conDiferencia: 0,
    colisiones: 1,
    sinAcreditacion: 1,
    pendientesLegitimos: 1,
    confirmadasConDiferencia: 0,
    semaforo: { verde: 2, amarillo: 1, rojo: 1, gris: 1 },
    totales: {
      valorEsperado: '3840.25',
      acreditado: '1500.00',
      diferencia: '-2340.25',
      cuadra: false,
      sumas: sumas(19, '4910.44', '220.97', '4689.47', '400.00', '449.22'),
    },
    creditosSinLiquidacion: { conteo: 1, monto: '150.00' },
    bancoListo: true,
    liquidacionesPorDecidir: 0,
  },
  liquidaciones: [
    {
      ...base,
      liquidacionId: 1,
      numeroLiquidacion: '52079069',
      numeroLiquidacion5d: '79069',
      fechaCorte: '2026-11-12',
      valesDesde: '2026-11-07',
      valesHasta: '2026-11-11',
      valorEsperado: '1000.00',
      acreditacion: credito(81, '2026-11-18', '1000.00', '79069'),
      diferencia: '0.00',
      resultado: 'CONFIRMADA',
      semaforo: 'VERDE',
      cruceBancarioId: 301,
      fechaPagoReal: '2026-11-18',
      fechaPago: '2026-11-18',
      origenFechaPago: 'ESTADO_DE_CUENTA',
      sumas: sumas(5, '1278.67', '57.50', '1221.17', '104.17', '117.00'),
    },
    {
      ...base,
      liquidacionId: 2,
      numeroLiquidacion: '80466992',
      numeroLiquidacion5d: '66992',
      fechaCorte: '2026-11-13',
      valesDesde: '2026-11-08',
      valesHasta: '2026-11-12',
      valorEsperado: '500.00',
      acreditacion: credito(82, '2026-11-19', '500.00', '66992'),
      diferencia: '0.00',
      resultado: 'CONFIRMADA',
      semaforo: 'VERDE',
      cruceBancarioId: 302,
      fechaPagoReal: '2026-11-19',
      fechaPago: '2026-11-19',
      origenFechaPago: 'ESTADO_DE_CUENTA',
      sumas: sumas(3, '639.33', '28.75', '610.58', '52.08', '58.50'),
    },
    {
      ...base,
      liquidacionId: 3,
      numeroLiquidacion: '84639822',
      numeroLiquidacion5d: '39822',
      fechaCorte: '2026-11-15',
      valesDesde: '2026-11-10',
      valesHasta: '2026-11-14',
      valorEsperado: '760.25',
      creditos: {
        movimientos: [credito(91, '2026-11-20', '760.25', '39822'), credito(92, '2026-11-21', '412.10', '39822')],
        suma: '1172.35',
        diferencia: '412.10',
      },
      resultado: 'COLISION',
      semaforo: 'AMARILLO',
      sumas: sumas(4, '972.09', '43.71', '928.38', '79.19', '88.94'),
    },
    {
      ...base,
      liquidacionId: 4,
      numeroLiquidacion: '20700846',
      numeroLiquidacion5d: '00846',
      fechaCorte: '2026-11-16',
      valesDesde: '2026-11-11',
      valesHasta: '2026-11-15',
      valorEsperado: '980.00',
      resultado: 'SIN_ACREDITACION',
      semaforo: 'ROJO',
      fechaPago: '2026-11-22',
      origenFechaPago: 'LIQUIDADOR',
      sumas: sumas(4, '1253.09', '56.35', '1196.74', '102.08', '114.66'),
    },
    {
      ...base,
      liquidacionId: 5,
      numeroLiquidacion: '31155720',
      numeroLiquidacion5d: '55720',
      fechaCorte: '2026-11-17',
      valesDesde: '2026-11-12',
      valesHasta: '2026-11-16',
      valorEsperado: '600.00',
      resultado: 'PENDIENTE_LEGITIMO',
      semaforo: 'GRIS',
      sumas: sumas(3, '767.26', '34.66', '732.60', '62.48', '70.12'),
    },
  ],
  creditosSinLiquidacion: [credito(93, '2026-11-19', '150.00', null)],
};

/** Lo que pide el panel al abrir el estado de cuenta del corte 7. */
export function apiDelEstadoDeCuenta7() {
  return { ...apiDelCorte7(), 'GET /cortes/7/estado-cuenta': ESTADO_DE_CUENTA_7 };
}
