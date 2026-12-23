import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { RUTA_CAMBIO_DE_CLAVE } from '../sesion/guardas';
import { Sesion } from '../sesion/sesion';
import { PARAMETRO_MOTIVO, PARAMETRO_VUELTA, SESION_VENCIDA, vueltaSegura } from '../sesion/vuelta';

/**
 * Si el servidor dice que no hay sesión, se olvida la del panel y se vuelve al acceso, que lo dice y, al entrar, regresa
 * a la pantalla en que se estaba (NAV-5; UXA-05).
 */
export const sesionVencida: HttpInterceptorFn = (peticion, siguiente) => {
  const sesion = inject(Sesion);
  const router = inject(Router);
  return siguiente(peticion).pipe(
    catchError((error: unknown) => {
      const esDeLaSesion = peticion.url.endsWith('/me') || peticion.url.includes('/auth/');
      if (error instanceof HttpErrorResponse && error.status === 401 && !esDeLaSesion) {
        sesion.olvidar();
        llevarAlAccesoPorVencimiento(router);
      }
      return throwError(() => error);
    }),
  );
};

/**
 * Si el servidor dice que antes hay que cambiar la contraseña (`403 CLAVE_POR_CAMBIAR`; DEC-075), a la pantalla para
 * cambiarla. El error sigue su camino: la pantalla que pidió los datos no muestra nada nuevo.
 */
export const clavePorCambiar: HttpInterceptorFn = (peticion, siguiente) => {
  const router = inject(Router);
  return siguiente(peticion).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 403 && codigoDe(error) === 'CLAVE_POR_CAMBIAR') {
        void router.navigateByUrl(RUTA_CAMBIO_DE_CLAVE);
      }
      return throwError(() => error);
    }),
  );
};

function codigoDe(error: HttpErrorResponse): string | null {
  const cuerpo: unknown = error.error;
  return typeof cuerpo === 'object' && cuerpo !== null && 'codigo' in cuerpo && typeof cuerpo.codigo === 'string'
    ? cuerpo.codigo
    : null;
}

/** Al acceso, con el aviso de que la sesión venció y la pantalla a la que volver. También lo usa el aviso (UXC-32). */
export function llevarAlAccesoPorVencimiento(router: Router): void {
  const vuelta = vueltaSegura(router.url);
  void router.navigate(['/acceso'], {
    queryParams: { [PARAMETRO_MOTIVO]: SESION_VENCIDA, ...(vuelta ? { [PARAMETRO_VUELTA]: vuelta } : {}) },
  });
}
