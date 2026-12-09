import { NombreDeIcono } from '../../shared/icono/icono';
import { AUDITAN, OPERAN } from '../sesion/guardas';

/** Un enlace del menú; sin roles, lo ven los cuatro roles de persona. */
export interface EnlaceDelMenu {
  texto: string;
  ruta: string;
  icono: NombreDeIcono;
  roles?: readonly string[];
  /** Activo solo en esa ruta exacta, no en las que cuelgan de ella. */
  exacta?: boolean;
}

export interface GrupoDelMenu {
  nombre: string;
  enlaces: EnlaceDelMenu[];
}

/**
 * El menú del marco (CUI-01), por módulo, como el inventario de pantallas (SCREEN_INVENTORY). Las guardas de las rutas
 * y los permisos del servidor siguen mandando: el menú solo esconde lo que el rol no puede abrir.
 */
export const MENU: GrupoDelMenu[] = [
  { nombre: 'Inicio', enlaces: [{ texto: 'Tablero', ruta: '/dashboard', icono: 'inicio' }] },
  {
    nombre: 'Insumos',
    enlaces: [
      { texto: 'Carga de archivos', ruta: '/carga', icono: 'subir', roles: OPERAN },
      { texto: 'Archivos recibidos', ruta: '/ingesta', icono: 'carpeta' },
    ],
  },
  {
    nombre: 'Conciliación',
    enlaces: [
      { texto: 'Cortes y corridas', ruta: '/corridas', icono: 'capas' },
      { texto: 'Sobrantes', ruta: '/sobrantes', icono: 'mas' },
    ],
  },
  {
    nombre: 'Salidas',
    enlaces: [
      { texto: 'Histórico', ruta: '/historico', icono: 'historial' },
      { texto: 'Auditoría', ruta: '/auditoria', icono: 'escudo', roles: AUDITAN },
    ],
  },
  { nombre: 'Configuración', enlaces: [{ texto: 'Reglas por liquidador', ruta: '/bank-packs', icono: 'ajustes' }] },
];

/**
 * Lo que es de un corte necesita su número, así que no puede ser un enlace fijo del menú (plan del rediseño §5): el
 * grupo «Este corte» aparece solo en las pantallas de un corte, después de «Conciliación».
 */
export function grupoDelCorte(corteId: string): GrupoDelMenu {
  return {
    nombre: 'Este corte',
    enlaces: [
      { texto: 'Resumen del corte', ruta: `/cortes/${corteId}`, icono: 'capas', exacta: true },
      { texto: 'Estado de cuenta', ruta: `/cortes/${corteId}/estado-cuenta`, icono: 'banco' },
      { texto: 'Errores', ruta: `/errores/${corteId}`, icono: 'bandeja' },
      { texto: 'Cruces por confirmar', ruta: `/cortes/${corteId}/cruces-propuestos`, icono: 'enlace' },
      { texto: 'Archivo para el ERP', ruta: `/exportacion/${corteId}`, icono: 'salida', roles: OPERAN },
      { texto: 'Exportables', ruta: `/cortes/${corteId}/exportables`, icono: 'descargar' },
    ],
  };
}

/**
 * El logotipo del menú (D1, AP-310). Es **provisional**: un PNG de 113 × 63 px en `public/`, hasta que llegue la
 * versión SVG oficial con la guía de estilos del cliente (Q-61). Para cambiarlo o quitarlo, basta con esta constante.
 */
export const LOGOTIPO: { ruta: string; texto: string } | null = { ruta: 'logo-veris.png', texto: 'Veris' };

/** El nombre de cada rol para la persona. */
export const NOMBRE_DEL_ROL: Record<string, string> = {
  ANALISTA: 'Analista',
  CONTADORA: 'Contadora',
  AUDITOR: 'Auditor',
  ADMIN: 'Administrador',
};
