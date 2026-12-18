import { Params } from '@angular/router';
import { NombreDeIcono } from '../../shared/icono/icono';
import { AUDITAN, OPERAN } from '../sesion/guardas';

/** Una pantalla de un corte a la que lleva el menú. */
export interface PantallaDeUnCorte {
  /** Cómo se nombra en el aviso de «Cortes»: «Para ver el estado de cuenta, elija primero un corte». */
  nombre: string;
  /** Su ruta con el número del corte. */
  delCorte: (corteId: string | number) => string;
}

const PANTALLAS_DE_UN_CORTE = {
  'estado-cuenta': { nombre: 'el estado de cuenta', delCorte: (corte) => `/cortes/${corte}/estado-cuenta` },
  errores: { nombre: 'los errores', delCorte: (corte) => `/errores/${corte}` },
  'cruces-propuestos': {
    nombre: 'los cruces por confirmar',
    delCorte: (corte) => `/cortes/${corte}/cruces-propuestos`,
  },
  exportacion: { nombre: 'el archivo para el ERP', delCorte: (corte) => `/exportacion/${corte}` },
  exportables: { nombre: 'los exportables', delCorte: (corte) => `/cortes/${corte}/exportables` },
} as const satisfies Record<string, PantallaDeUnCorte>;

/** La clave de una pantalla de un corte: la que lleva el menú a «Cortes» en `?para=` (AP-319). */
export type ClaveDePantalla = keyof typeof PANTALLAS_DE_UN_CORTE;

/** Parámetro con que el menú dice a «Cortes» qué pantalla se pidió sin corte (AP-319). */
export const PARAMETRO_PARA = 'para';

/** La pantalla de un corte con esa clave; `null` si la clave, que llega en la dirección, no es una de ellas. */
export function pantallaDeUnCorte(clave: string | null | undefined): PantallaDeUnCorte | null {
  return clave && Object.hasOwn(PANTALLAS_DE_UN_CORTE, clave) ? PANTALLAS_DE_UN_CORTE[clave as ClaveDePantalla] : null;
}

/** Un enlace del menú; sin roles, lo ven los cuatro roles de persona. */
export interface EnlaceDelMenu {
  texto: string;
  /** La ruta; en una pantalla de un corte, la de «Cortes», adonde lleva si todavía no hay corte. */
  ruta: string;
  icono: NombreDeIcono;
  roles?: readonly string[];
  /** Pantalla de un corte: lleva al corte que se ve o al último que se abrió. */
  pantalla?: ClaveDePantalla;
  /** Las rutas en que queda activo; sin ellas, la suya y las que cuelgan de ella. */
  activaEn?: readonly RegExp[];
  /** «Último corte abierto» (NAV-3): lleva al corte que se ve o al último que se abrió; sin ninguno, no se muestra. */
  ultimoCorte?: true;
}

export interface GrupoDelMenu {
  /** Sin nombre, el grupo va sin título: «Resumen», arriba de todo, como en el prototipo. */
  nombre: string;
  enlaces: EnlaceDelMenu[];
}

const CORTES = '/corridas';

/**
 * El menú del marco (CUI-01), con las entradas y el orden del prototipo del rediseño (AP-313). Las pantallas de un
 * corte están siempre a la vista: van al corte que se está viendo o al último que se abrió; si no hay ninguno, a
 * «Cortes», para elegirlo, con la pantalla pedida en `?para=` (AP-319). Sin insignias de conteo: el
 * contrato no trae los totales (plan §4, C7). Las guardas de las rutas y los permisos del servidor siguen mandando: el
 * menú solo esconde lo que el rol no puede abrir.
 */
export const MENU: GrupoDelMenu[] = [
  { nombre: '', enlaces: [{ texto: 'Resumen', ruta: '/dashboard', icono: 'inicio' }] },
  {
    nombre: 'Insumos',
    enlaces: [
      { texto: 'Carga de archivos', ruta: '/carga', icono: 'subir', roles: OPERAN },
      { texto: 'Archivos recibidos', ruta: '/ingesta', icono: 'documento' },
    ],
  },
  {
    nombre: 'Conciliación',
    enlaces: [
      // «Cortes», no «Cortes»: ante la persona, «corrida» es «preparación» o «conciliación» (NAV-7)
      { texto: 'Cortes', ruta: CORTES, icono: 'capas', activaEn: [/^\/corridas(\/|$)/] },
      {
        texto: 'Último corte abierto',
        ruta: CORTES,
        icono: 'calendario',
        ultimoCorte: true,
        activaEn: [/^\/cortes\/[^/]+$/, /^\/cortes\/[^/]+\/vouchers\//],
      },
      {
        texto: 'Estado de cuenta',
        ruta: CORTES,
        icono: 'banco',
        pantalla: 'estado-cuenta',
        activaEn: [/^\/cortes\/[^/]+\/estado-cuenta/],
      },
      {
        texto: 'Errores',
        ruta: CORTES,
        icono: 'exclamacion',
        pantalla: 'errores',
        activaEn: [/^\/errores\//],
      },
      {
        texto: 'Cruces por confirmar',
        ruta: CORTES,
        icono: 'enlace',
        pantalla: 'cruces-propuestos',
        activaEn: [/^\/cortes\/[^/]+\/cruces-propuestos/],
      },
      { texto: 'Sobrantes', ruta: '/sobrantes', icono: 'mas' },
    ],
  },
  {
    nombre: 'Salidas',
    enlaces: [
      {
        texto: 'Archivo para el ERP',
        ruta: CORTES,
        icono: 'descargar',
        roles: OPERAN,
        pantalla: 'exportacion',
        activaEn: [/^\/exportacion\//],
      },
      {
        texto: 'Exportables',
        ruta: CORTES,
        icono: 'documento-verificado',
        pantalla: 'exportables',
        activaEn: [/^\/cortes\/[^/]+\/exportables/],
      },
      { texto: 'Histórico', ruta: '/historico', icono: 'reloj' },
      { texto: 'Auditoría', ruta: '/auditoria', icono: 'escudo', roles: AUDITAN },
    ],
  },
  { nombre: 'Configuración', enlaces: [{ texto: 'Reglas por liquidador', ruta: '/bank-packs', icono: 'ajustes' }] },
];

/** Adónde lleva un enlace del menú, con sus parámetros. */
export interface Destino {
  ruta: string;
  parametros: Params | null;
}

/**
 * Adónde lleva un enlace: la pantalla del corte, si es de un corte y hay corte. Sin corte, su ruta, que es la de
 * «Cortes», con la pantalla pedida para que allí se diga qué falta (AP-319).
 */
export function destinoDe(enlace: EnlaceDelMenu, corteId: string | null): Destino {
  if (enlace.ultimoCorte) {
    return { ruta: corteId ? `/cortes/${corteId}` : enlace.ruta, parametros: null };
  }
  if (!enlace.pantalla) {
    return { ruta: enlace.ruta, parametros: null };
  }
  return corteId
    ? { ruta: PANTALLAS_DE_UN_CORTE[enlace.pantalla].delCorte(corteId), parametros: null }
    : { ruta: enlace.ruta, parametros: { [PARAMETRO_PARA]: enlace.pantalla } };
}

/** Si el enlace es el de la pantalla abierta (`camino`, sin parámetros). */
export function estaActivo(enlace: EnlaceDelMenu, camino: string): boolean {
  if (enlace.activaEn) {
    return enlace.activaEn.some((patron) => patron.test(camino));
  }
  return camino === enlace.ruta || camino.startsWith(enlace.ruta + '/');
}

/**
 * El logotipo del menú (D1, AP-310). Es **provisional**: un PNG de 113 × 63 px en `public/`, hasta que llegue la
 * versión SVG oficial con la guía de estilos del cliente (Q-61). Cuando llegue, se deja en `public/` y se pone su ruta
 * en `vectorial`: el menú la usa y el PNG queda de respaldo (plan de la iteración 2, 1.14). Mientras sea `null`, no se
 * apunta a un archivo que no existe. Para cambiarlo o quitarlo, basta con esta constante.
 */
export const LOGOTIPO: { ruta: string; vectorial: string | null; texto: string } | null = {
  ruta: 'logo-veris.png',
  vectorial: null,
  texto: 'Veris',
};

/** El nombre de cada rol para la persona. */
export const NOMBRE_DEL_ROL: Record<string, string> = {
  ANALISTA: 'Analista',
  CONTADORA: 'Contadora',
  AUDITOR: 'Auditor',
  ADMIN: 'Administrador',
};
