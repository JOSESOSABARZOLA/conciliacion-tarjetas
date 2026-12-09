import { NombreDeIcono } from '../../shared/icono/icono';
import { AUDITAN, OPERAN } from '../sesion/guardas';

/** Un enlace del menú; sin roles, lo ven los cuatro roles de persona. */
export interface EnlaceDelMenu {
  texto: string;
  /** La ruta; en una pantalla de un corte, la de «Cortes y corridas», adonde lleva si todavía no hay corte. */
  ruta: string;
  icono: NombreDeIcono;
  roles?: readonly string[];
  /** Pantalla de un corte: su ruta con el número del corte. */
  delCorte?: (corteId: string) => string;
  /** Las rutas en que queda activo; sin ellas, la suya y las que cuelgan de ella. */
  activaEn?: readonly RegExp[];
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
 * «Cortes y corridas», para elegirlo. Sin insignias de conteo: el contrato no trae los totales (plan §4, C7). Las
 * guardas de las rutas y los permisos del servidor siguen mandando: el menú solo esconde lo que el rol no puede abrir.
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
      {
        texto: 'Cortes y corridas',
        ruta: CORTES,
        icono: 'capas',
        activaEn: [/^\/corridas(\/|$)/, /^\/cortes\/[^/]+$/, /^\/cortes\/[^/]+\/vouchers\//],
      },
      {
        texto: 'Estado de cuenta',
        ruta: CORTES,
        icono: 'banco',
        delCorte: (corte) => `/cortes/${corte}/estado-cuenta`,
        activaEn: [/^\/cortes\/[^/]+\/estado-cuenta/],
      },
      {
        texto: 'Errores',
        ruta: CORTES,
        icono: 'exclamacion',
        delCorte: (corte) => `/errores/${corte}`,
        activaEn: [/^\/errores\//],
      },
      {
        texto: 'Cruces por confirmar',
        ruta: CORTES,
        icono: 'enlace',
        delCorte: (corte) => `/cortes/${corte}/cruces-propuestos`,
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
        delCorte: (corte) => `/exportacion/${corte}`,
        activaEn: [/^\/exportacion\//],
      },
      {
        texto: 'Exportables',
        ruta: CORTES,
        icono: 'documento-verificado',
        delCorte: (corte) => `/cortes/${corte}/exportables`,
        activaEn: [/^\/cortes\/[^/]+\/exportables/],
      },
      { texto: 'Histórico', ruta: '/historico', icono: 'reloj' },
      { texto: 'Auditoría', ruta: '/auditoria', icono: 'escudo', roles: AUDITAN },
    ],
  },
  { nombre: 'Configuración', enlaces: [{ texto: 'Reglas por liquidador', ruta: '/bank-packs', icono: 'ajustes' }] },
];

/** Adónde lleva un enlace: la pantalla del corte, si es de un corte y hay corte; si no, su ruta. */
export function destinoDe(enlace: EnlaceDelMenu, corteId: string | null): string {
  return enlace.delCorte && corteId ? enlace.delCorte(corteId) : enlace.ruta;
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
