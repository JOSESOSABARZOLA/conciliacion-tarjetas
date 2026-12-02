import { AUDITAN, OPERAN } from '../sesion/guardas';

/** Un enlace del menú; sin roles, lo ven los cuatro roles de persona. */
export interface EnlaceDelMenu {
  texto: string;
  ruta: string;
  roles?: readonly string[];
}

export interface GrupoDelMenu {
  nombre: string;
  enlaces: EnlaceDelMenu[];
}

/**
 * El menú del marco (CUI-01), por módulo, como el inventario de pantallas (SCREEN_INVENTORY). Lo que es de un corte
 * (errores, estado de cuenta, archivo para el ERP, exportables) se abre desde el corte. Las guardas de las rutas y
 * los permisos del servidor siguen mandando: el menú solo esconde lo que el rol no puede abrir.
 */
export const MENU: GrupoDelMenu[] = [
  { nombre: 'Inicio', enlaces: [{ texto: 'Tablero', ruta: '/dashboard' }] },
  {
    nombre: 'Insumos',
    enlaces: [
      { texto: 'Carga de archivos', ruta: '/carga', roles: OPERAN },
      { texto: 'Archivos recibidos', ruta: '/ingesta' },
    ],
  },
  {
    nombre: 'Conciliación',
    enlaces: [
      { texto: 'Cortes y corridas', ruta: '/corridas' },
      { texto: 'Sobrantes', ruta: '/sobrantes' },
    ],
  },
  {
    nombre: 'Consulta y salidas',
    enlaces: [
      { texto: 'Histórico', ruta: '/historico' },
      { texto: 'Auditoría', ruta: '/auditoria', roles: AUDITAN },
    ],
  },
  { nombre: 'Configuración', enlaces: [{ texto: 'Reglas por liquidador', ruta: '/bank-packs' }] },
];

/** El nombre de cada rol para la persona. */
export const NOMBRE_DEL_ROL: Record<string, string> = {
  ANALISTA: 'Analista',
  CONTADORA: 'Contadora',
  AUDITOR: 'Auditor',
  ADMIN: 'Administrador',
};
