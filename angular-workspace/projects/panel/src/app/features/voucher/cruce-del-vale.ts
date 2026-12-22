import { CruceDelVale, DetalleDeVoucher } from '../../core/api/contrato';
import { FilaDeComparacion } from '../../shared/comparador/comparador';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';

/** Los datos que se comparan entre el vale y su cuenta por cobrar, en el orden en que los da el backend (AP-306). */
const COMPARABLES = ['lote', 'voucher', 'autorizacion', 'fecha', 'valor'] as const;
type DatoComparable = (typeof COMPARABLES)[number];

const NOMBRES_COMPARABLES: Record<DatoComparable, string> = {
  lote: 'Lote',
  voucher: 'Número de vale',
  autorizacion: 'Autorización',
  fecha: 'Fecha',
  valor: 'Valor',
};

function esComparable(dato: string): dato is DatoComparable {
  return (COMPARABLES as readonly string[]).includes(dato);
}

/**
 * La comparación del vale con su cuenta por cobrar (UXC-26): lo que no coincide va primero (lo ordena el comparador);
 * después, las llaves de la regla en el orden del pack y los demás datos. Si coinciden lo dice el backend, que compara
 * los datos normalizados: el panel no compara. El asiento solo existe en el ERP.
 */
export function comparacionDelVale(detalle: DetalleDeVoucher | null): FilaDeComparacion[] {
  const cruce = detalle?.cruce;
  if (!detalle || !cruce) {
    return [];
  }
  const { vale } = detalle;
  const cuenta = cruce.cuentaPorCobrar;
  const valores: Record<DatoComparable, [string | null, string | null]> = {
    lote: [vale.lote, cuenta.lote],
    voucher: [vale.voucher, cuenta.voucher],
    autorizacion: [vale.autorizacion, cuenta.autorizacion],
    fecha: [formatearFecha(vale.fecha), formatearFecha(cuenta.fecha)],
    valor: [formatearImporte(vale.valor), formatearImporte(cuenta.valor)],
  };
  const llaves = cruce.llaves.filter(esComparable);
  const resto = COMPARABLES.filter((dato) => !llaves.includes(dato));
  return [
    ...[...llaves, ...resto].map((dato) => ({
      dato: NOMBRES_COMPARABLES[dato],
      a: valores[dato][0],
      b: valores[dato][1],
      llave: llaves.includes(dato),
      coincide: !cruce.noCoinciden.includes(dato),
    })),
    { dato: 'Asiento', a: null, b: cuenta.asiento, coincide: null, nota: 'Solo en el ERP' },
  ];
}

/**
 * El estado del cruce para la etiqueta: uno exacto que no confirmó nadie lo confirmó el motor, no una persona (UXI-10).
 * Los datos son los del contrato: el tipo del cruce y quién lo confirmó.
 */
export function estadoDelCruce(cruce: CruceDelVale): string {
  return cruce.estado === 'CONFIRMADO' && cruce.tipo === 'EXACTO' && !cruce.confirmadoPor ? 'CONFIRMADO_POR_EL_MOTOR' : cruce.estado;
}
