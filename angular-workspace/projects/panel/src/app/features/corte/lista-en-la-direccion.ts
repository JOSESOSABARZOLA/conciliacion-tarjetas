import { ParamMap, Params } from '@angular/router';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';

/**
 * El estado de la lista de vouchers del corte, tal como se guarda en la dirección (AP-305): con los nombres de los
 * parámetros de OPA-022, los mismos de la exportación, para que Atrás y «Volver al corte» la devuelvan como estaba.
 */
export interface EstadoDeLaLista {
  estados: string[];
  marca: string | null;
  texto: string;
  orden: string;
  tamano: number;
  pagina: number;
}

/** Los valores que la lista admite; el primero de cada lista es el que se usa por omisión. */
export interface OpcionesDeLaLista {
  estados: readonly string[];
  ordenes: readonly string[];
  tamanos: readonly number[];
}

/** El mismo límite que el campo de búsqueda. */
const LARGO_DE_LA_BUSQUEDA = 100;
/** Un código de marca: letras, dígitos y separadores simples, nunca una expresión. */
const MARCA = /^[\p{L}\p{N}][\p{L}\p{N} _.-]{0,39}$/u;

/** La lista de vales con los parámetros de OPA-022, sobre el estado de lista común (UX-04 UXT-03). */
function esquemaDe(opciones: OpcionesDeLaLista) {
  return {
    estados: { tipo: 'varias', parametro: 'estado', opciones: opciones.estados },
    marca: { tipo: 'patron', parametro: 'marca', patron: MARCA },
    texto: { tipo: 'texto', parametro: 'q', largo: LARGO_DE_LA_BUSQUEDA },
    orden: { tipo: 'opcion', parametro: 'sort', opciones: opciones.ordenes },
    tamano: { tipo: 'numero', parametro: 'size', opciones: opciones.tamanos },
    pagina: { tipo: 'pagina', parametro: 'page' },
  } as const satisfies EsquemaDeLista;
}

/**
 * Lee la lista de la dirección. La dirección es un dato no confiable (DEC-014): lo que no se reconoce se ignora y queda
 * el valor por omisión.
 */
export function leerDeLaDireccion(consulta: ParamMap, opciones: OpcionesDeLaLista): EstadoDeLaLista {
  return leerLista(consulta, esquemaDe(opciones));
}

/** Lo que se escribe en la dirección: solo lo que difiere del valor por omisión, para que sin filtros quede limpia. */
export function aLaDireccion(estado: EstadoDeLaLista, opciones: OpcionesDeLaLista): Params {
  return escribirLista(estado, esquemaDe(opciones));
}
