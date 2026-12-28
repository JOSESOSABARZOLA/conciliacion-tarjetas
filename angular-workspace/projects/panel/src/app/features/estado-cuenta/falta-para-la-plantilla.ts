import { ResumenEstadoDeCuenta } from '../../core/api/contrato';

/**
 * Qué falta para descargar la plantilla de apoyo (AP-403), con lo que dice el servidor: el estado de cuenta, decidir
 * algunas liquidaciones o que el banco pague alguna. Nulo si ya se puede.
 */
export type FaltaParaLaPlantilla = { que: 'ESTADO_DE_CUENTA' } | { que: 'DECIDIR'; cuantas: number } | { que: 'PAGO' } | null;

export function faltaParaLaPlantilla(resumen: ResumenEstadoDeCuenta): FaltaParaLaPlantilla {
  if (!resumen.bancoListo) {
    const cuantas = resumen.liquidacionesPorDecidir;
    return cuantas === 0 ? { que: 'ESTADO_DE_CUENTA' } : { que: 'DECIDIR', cuantas };
  }
  return resumen.confirmadas + resumen.confirmadasConDiferencia === 0 ? { que: 'PAGO' } : null;
}
