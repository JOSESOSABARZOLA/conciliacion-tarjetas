import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Sesion } from './sesion';
import { PARAMETRO_VUELTA } from './vuelta';

/** Quienes operan: analista, contadora y administrador. */
export const OPERAN = ['ANALISTA', 'CONTADORA', 'ADMIN'] as const;
/** Los cuatro roles de persona. */
export const CONSULTAN = ['ANALISTA', 'CONTADORA', 'AUDITOR', 'ADMIN'] as const;
/** Quienes ven la auditoría: contadora, auditor y administrador (SCR-017). */
export const AUDITAN = ['CONTADORA', 'AUDITOR', 'ADMIN'] as const;

/**
 * Sin sesión, al acceso, con la pantalla pedida para volver a ella al entrar (NAV-5); con un rol sin permiso, a «Acceso
 * denegado» (SCR-021). No sustituye a los permisos del servidor.
 */
export function conRol(roles: readonly string[]): CanActivateFn {
  return async (_ruta, estado) => {
    const sesion = inject(Sesion);
    const router = inject(Router);
    const usuario = await sesion.cargar();
    if (!usuario) {
      const pedida = estado?.url;
      return pedida && pedida !== '/' && pedida !== '/dashboard'
        ? router.createUrlTree(['/acceso'], { queryParams: { [PARAMETRO_VUELTA]: pedida } })
        : router.parseUrl('/acceso');
    }
    return roles.includes(usuario.rol) ? true : router.parseUrl('/sin-acceso');
  };
}
