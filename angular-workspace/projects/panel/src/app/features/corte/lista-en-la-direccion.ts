import { ParamMap, Params } from '@angular/router';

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
const PAGINA = /^\d{1,6}$/;

/**
 * Lee la lista de la dirección. La dirección es un dato no confiable (DEC-014): lo que no se reconoce se ignora y queda
 * el valor por omisión.
 */
export function leerDeLaDireccion(consulta: ParamMap, opciones: OpcionesDeLaLista): EstadoDeLaLista {
  const estados = new Set((consulta.get('estado') ?? '').split(','));
  const marca = consulta.get('marca');
  const orden = consulta.get('sort');
  const tamano = Number(consulta.get('size'));
  const pagina = consulta.get('page') ?? '';
  return {
    estados: opciones.estados.filter((estado) => estados.has(estado)),
    marca: marca !== null && MARCA.test(marca) ? marca : null,
    texto: (consulta.get('q') ?? '').trim().slice(0, LARGO_DE_LA_BUSQUEDA),
    orden: orden !== null && opciones.ordenes.includes(orden) ? orden : opciones.ordenes[0],
    tamano: opciones.tamanos.includes(tamano) ? tamano : opciones.tamanos[0],
    pagina: PAGINA.test(pagina) ? Number(pagina) : 0,
  };
}

/** Lo que se escribe en la dirección: solo lo que difiere del valor por omisión, para que sin filtros quede limpia. */
export function aLaDireccion(estado: EstadoDeLaLista, opciones: OpcionesDeLaLista): Params {
  const texto = estado.texto.trim();
  return {
    estado: estado.estados.length > 0 ? estado.estados.join(',') : null,
    marca: estado.marca,
    q: texto === '' ? null : texto,
    sort: estado.orden === opciones.ordenes[0] ? null : estado.orden,
    size: estado.tamano === opciones.tamanos[0] ? null : estado.tamano,
    page: estado.pagina === 0 ? null : estado.pagina,
  };
}
