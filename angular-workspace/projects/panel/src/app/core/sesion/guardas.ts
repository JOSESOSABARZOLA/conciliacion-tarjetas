import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Sesion } from './sesion';

/** Quienes operan: analista, contadora y administrador. */
export const OPERAN = ['ANALISTA', 'CONTADORA', 'ADMIN'] as const;
/** Los cuatro roles de persona. */
export const CONSULTAN = ['ANALISTA', 'CONTADORA', 'AUDITOR', 'ADMIN'] as const;
/** Quienes ven la auditoría: contadora, auditor y administrador (SCR-017). */
export const AUDITAN = ['CONTADORA', 'AUDITOR', 'ADMIN'] as const;

/** Sin sesión, al acceso; con un rol sin permiso, a «Acceso denegado» (SCR-021). No sustituye a los permisos del servidor. */
export function conRol(roles: readonly string[]): CanActivateFn {
  return async () => {
    const sesion = inject(Sesion);
    const router = inject(Router);
    const usuario = await sesion.cargar();
    if (!usuario) {
      return router.parseUrl('/acceso');
    }
    return roles.includes(usuario.rol) ? true : router.parseUrl('/sin-acceso');
  };
}
