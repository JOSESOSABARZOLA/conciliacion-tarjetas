import { ParamMap, Params } from '@angular/router';

/**
 * El estado de una lista (filtros, orden, tamaño y página) guardado en la dirección, para que «Atrás», recargar o
 * compartir el enlace la devuelvan como estaba (FRONTEND_COMPONENT_DESIGN §6.1, AP-057; UX-04 UXT-03; UXD-24).
 *
 * La dirección es un dato no confiable (DEC-014): cada parámetro se valida contra su campo y lo que no se reconoce se
 * ignora y queda el valor por omisión. Al escribir, solo va lo que difiere del valor por omisión, para que la dirección
 * sin filtros quede limpia.
 */
export type CampoDeLista =
  /** Una opción de una lista; por omisión, la primera. */
  | { tipo: 'opcion'; parametro: string; opciones: readonly string[] }
  /** Varias opciones de una lista, separadas por coma; por omisión, ninguna. Se devuelven en el orden de la lista. */
  | { tipo: 'varias'; parametro: string; opciones: readonly string[] }
  /** Un número de una lista, como el tamaño de página; por omisión, el primero. */
  | { tipo: 'numero'; parametro: string; opciones: readonly number[] }
  /** Una página: un entero de hasta seis cifras; por omisión, la 0. */
  | { tipo: 'pagina'; parametro: string }
  /** Un texto libre, sin espacios a los lados y con su largo máximo; por omisión, vacío. */
  | { tipo: 'texto'; parametro: string; largo: number }
  /** Un texto que tiene que cumplir un patrón, como un código; por omisión, ninguno. */
  | { tipo: 'patron'; parametro: string; patron: RegExp };

export type EsquemaDeLista = Record<string, CampoDeLista>;

type ValorDe<C extends CampoDeLista> = C extends { tipo: 'opcion' }
  ? string
  : C extends { tipo: 'varias' }
    ? string[]
    : C extends { tipo: 'numero' | 'pagina' }
      ? number
      : C extends { tipo: 'texto' }
        ? string
        : string | null;

export type EstadoDeLista<E extends EsquemaDeLista> = { [K in keyof E]: ValorDe<E[K]> };

const PAGINA = /^\d{1,6}$/;

function porOmision(campo: CampoDeLista): unknown {
  switch (campo.tipo) {
    case 'opcion':
    case 'numero':
      return campo.opciones[0];
    case 'varias':
      return [];
    case 'pagina':
      return 0;
    case 'texto':
      return '';
    case 'patron':
      return null;
  }
}

function leerCampo(consulta: ParamMap, campo: CampoDeLista): unknown {
  const valor = consulta.get(campo.parametro);
  switch (campo.tipo) {
    case 'opcion':
      return valor !== null && campo.opciones.includes(valor) ? valor : campo.opciones[0];
    case 'varias': {
      const elegidas = new Set((valor ?? '').split(','));
      return campo.opciones.filter((opcion) => elegidas.has(opcion));
    }
    case 'numero': {
      const numero = Number(valor);
      return campo.opciones.includes(numero) ? numero : campo.opciones[0];
    }
    case 'pagina':
      return PAGINA.test(valor ?? '') ? Number(valor) : 0;
    case 'texto':
      return (valor ?? '').trim().slice(0, campo.largo);
    case 'patron':
      return valor !== null && campo.patron.test(valor) ? valor : null;
  }
}

function escribirCampo(campo: CampoDeLista, valor: unknown): string | number | null {
  switch (campo.tipo) {
    case 'varias': {
      const elegidas = valor as string[];
      return elegidas.length > 0 ? elegidas.join(',') : null;
    }
    case 'texto': {
      const texto = (valor as string).trim();
      return texto === '' ? null : texto;
    }
    default:
      return valor === porOmision(campo) ? null : (valor as string | number | null);
  }
}

/** Lee la lista de la dirección. */
export function leerLista<E extends EsquemaDeLista>(consulta: ParamMap, esquema: E): EstadoDeLista<E> {
  return Object.fromEntries(Object.entries(esquema).map(([clave, campo]) => [clave, leerCampo(consulta, campo)])) as EstadoDeLista<E>;
}

/** Lo que se escribe en la dirección: cada parámetro, o `null` si tiene su valor por omisión (así desaparece). */
export function escribirLista<E extends EsquemaDeLista>(estado: EstadoDeLista<E>, esquema: E): Params {
  return Object.fromEntries(Object.entries(esquema).map(([clave, campo]) => [campo.parametro, escribirCampo(campo, estado[clave])]));
}
