import type { Usuario } from '../../projects/panel/src/app/core/api/contrato';
import { ANALISTA } from './semana-de-ejemplo';

const persona = (id: number, nombre: string, rol: Usuario['rol'], cambios: Partial<Usuario> = {}): Usuario => ({
  id,
  nombre,
  email: `persona${id}@sintetico.invalid`,
  rol,
  activo: true,
  bloqueado: false,
  bloqueadoHasta: null,
  cambiarClave: false,
  ...cambios,
});

/** Las personas del panel: datos **sintéticos e inventados**. La primera es la que tiene la sesión. */
export const USUARIOS: Usuario[] = [
  persona(1, 'Alba Administradora', 'ADMIN'),
  persona(2, 'Ana Analista', 'ANALISTA', { bloqueado: true, bloqueadoHasta: '2026-12-02T10:30:00-05:00', cambiarClave: true }),
  persona(3, 'Aurelio Auditor de Nombre Largo y Compuesto', 'AUDITOR', { activo: false }),
];

/** Lo que pide «Usuarios» con la sesión de quien administra, en un ambiente con contraseñas. */
export function apiDeLosUsuarios() {
  return {
    'GET /me': { ...ANALISTA, id: 1, nombre: 'Alba Administradora', email: 'persona1@sintetico.invalid', rol: 'ADMIN' as const },
    'GET /auth/modo': { modo: 'CONTRASENA', claveLongitudMinima: 12 },
    'GET /usuarios': USUARIOS,
  };
}
