/**
 * Los formatos de Ecuador (CUI-23; UI_DESIGN_GUIDELINES §5): dinero «USD 748.917,92», fechas dd-mmm-aaaa y horas en
 * America/Guayaquil. El importe se formatea sobre el texto que manda el backend, sin convertirlo a número: el panel no
 * recalcula cifras.
 */

const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
const ZONA = 'America/Guayaquil';
const SIN_VALOR = '—';

/** «1520.30» → «USD 1.520,30»; «-15.3» → «USD -15,30». Un texto que no es un importe se devuelve tal cual. */
export function formatearImporte(importe: string | null | undefined): string {
  if (importe === null || importe === undefined || importe.trim() === '') {
    return SIN_VALOR;
  }
  const partes = /^(-?)(\d+)(?:\.(\d+))?$/.exec(importe.trim());
  if (!partes) {
    return importe;
  }
  const [, signo, entero, decimales = ''] = partes;
  const miles = entero.replace(/^0+(?=\d)/, '').replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  const centavos = (decimales + '00').slice(0, Math.max(2, decimales.length));
  return `USD ${signo}${miles},${centavos}`;
}

/**
 * Un importe con punto y dos decimales dentro de una frase del backend: «197.23», «-5.00». No lo es si va pegado a una
 * letra, a otro dígito o a un punto o coma (versiones como «0.23.0», fechas con puntos, un importe ya con formato), ni si
 * le sigue un «%»; el punto final de la frase sí puede seguirle.
 */
const IMPORTE_EN_FRASE = /(?<![\p{L}\d.,])-?\d+\.\d{2}(?!\d|[.,]\d|\s?%)/gu;

/**
 * UXQ-07 (AP-437): los importes de una frase del backend con el formato del panel, solo para mostrarla: «AX tiene el
 * mismo lote y vale por 197.23» → «… vale por USD 197,23». El resto de la frase no cambia. Lo que se descarga o se
 * exporta no pasa por aquí: los archivos generados siguen como los escribe el backend.
 */
export function importesLegibles(texto: string): string;
export function importesLegibles(texto: string | null | undefined): string | null;
export function importesLegibles(texto: string | null | undefined): string | null {
  if (texto === null || texto === undefined) {
    return null;
  }
  return texto.replace(IMPORTE_EN_FRASE, (importe) => formatearImporte(importe));
}

/**
 * «26.32» → «26,32 %» (D5, AP-310). Solo cambia el separador del texto que manda el backend, sin convertirlo a número:
 * el panel no recalcula porcentajes. Un texto que no es un porcentaje se devuelve tal cual.
 */
export function formatearPorcentaje(porcentaje: string | null | undefined): string {
  if (porcentaje === null || porcentaje === undefined || porcentaje.trim() === '') {
    return SIN_VALOR;
  }
  const partes = /^(-?\d+)(?:\.(\d+))?$/.exec(porcentaje.trim());
  if (!partes) {
    return porcentaje;
  }
  const [, entero, decimales] = partes;
  return decimales === undefined ? `${entero} %` : `${entero},${decimales} %`;
}

/** «2026-11-17» → «17-nov-2026». Una marca de tiempo se lleva antes a su fecha en Ecuador. */
export function formatearFecha(valor: string | null | undefined): string {
  if (!valor) {
    return SIN_VALOR;
  }
  const soloFecha = /^(\d{4})-(\d{2})-(\d{2})$/.exec(valor);
  if (soloFecha) {
    return `${soloFecha[3]}-${MESES[Number(soloFecha[2]) - 1]}-${soloFecha[1]}`;
  }
  const partes = partesEnEcuador(valor);
  return partes ? `${partes.dia}-${MESES[partes.mes - 1]}-${partes.anio}` : valor;
}

/**
 * Las fechas de un corte en corto, como el prototipo: «04 al 10-nov-2026» en el mismo mes, «28-nov al 04-dic-2026» en
 * el mismo año y, si no, las dos completas. Solo da formato: no calcula fechas.
 */
export function formatearRangoDeFechas(desde: string, hasta: string): string {
  const inicio = /^(\d{4})-(\d{2})-(\d{2})$/.exec(desde);
  const fin = /^(\d{4})-(\d{2})-(\d{2})$/.exec(hasta);
  if (!inicio || !fin || inicio[1] !== fin[1]) {
    return `${formatearFecha(desde)} al ${formatearFecha(hasta)}`;
  }
  const mesDeInicio = inicio[2] === fin[2] ? '' : `-${MESES[Number(inicio[2]) - 1]}`;
  return `${inicio[3]}${mesDeInicio} al ${formatearFecha(hasta)}`;
}

/** Las fechas de los vales de un corte o de una liquidación, tal como llegan del servidor (AP-442). */
export interface FechasDeLosVales {
  valesDesde: string | null;
  valesHasta: string | null;
}

/** Lo que se dice de un corte sin vales guardados todavía: sus fechas se ven al prepararlo (AP-444). */
export const AVISO_SIN_FECHAS_DE_LOS_VALES = 'las fechas de los vales se ven al prepararlo';

/**
 * Las fechas de un corte o de una liquidación que ve la persona: las de su vale más antiguo y su vale más reciente, tal
 * como constan en los archivos, en corto: «12 al 26-nov-2026», o «12-nov-2026» si son el mismo día. Nunca la semana
 * calculada del corte, que no consta en ningún archivo (AP-442). Sin vales guardados, nulo (AP-444).
 */
export function fechasDeLosVales(fechas: FechasDeLosVales): string | null {
  const { valesDesde, valesHasta } = fechas;
  if (!valesDesde || !valesHasta) {
    return null;
  }
  return valesDesde === valesHasta ? formatearFecha(valesDesde) : formatearRangoDeFechas(valesDesde, valesHasta);
}

/** El nombre de un corte por sus vales: «Corte del 12 al 26-nov-2026»; sin vales guardados, «Corte por preparar». */
export function nombreDelCorte(fechas: FechasDeLosVales): string {
  const rango = fechasDeLosVales(fechas);
  return rango === null ? 'Corte por preparar' : `Corte del ${rango}`;
}

/** «2026-11-16 a 2026-11-30» → «16-nov-2026 a 30-nov-2026»; otro texto se devuelve tal cual. */
export function formatearPeriodo(periodo: string | null | undefined): string {
  if (!periodo) {
    return SIN_VALOR;
  }
  const rango = /^(\d{4}-\d{2}-\d{2}) a (\d{4}-\d{2}-\d{2})$/.exec(periodo);
  return rango ? `${formatearFecha(rango[1])} a ${formatearFecha(rango[2])}` : periodo;
}

/** «2026-12-02T01:38:04Z» → «01-dic-2026 20:38», la hora de Ecuador. */
export function formatearFechaHora(valor: string | null | undefined): string {
  if (!valor) {
    return SIN_VALOR;
  }
  const partes = partesEnEcuador(valor);
  return partes ? `${partes.dia}-${MESES[partes.mes - 1]}-${partes.anio} ${partes.hora}:${partes.minuto}` : valor;
}

interface PartesDeFecha {
  dia: string;
  mes: number;
  anio: string;
  hora: string;
  minuto: string;
}

function partesEnEcuador(valor: string): PartesDeFecha | null {
  const momento = new Date(valor);
  if (Number.isNaN(momento.getTime())) {
    return null;
  }
  const partes = new Intl.DateTimeFormat('en-GB', {
    timeZone: ZONA,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(momento);
  const de = (tipo: Intl.DateTimeFormatPartTypes) => partes.find((parte) => parte.type === tipo)?.value ?? '';
  return { dia: de('day'), mes: Number(de('month')), anio: de('year'), hora: de('hour'), minuto: de('minute') };
}
