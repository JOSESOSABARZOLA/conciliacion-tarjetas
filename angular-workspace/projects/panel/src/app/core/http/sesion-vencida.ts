import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Sesion } from '../sesion/sesion';

/** Si el servidor dice que no hay sesión, se olvida la del panel y se vuelve al acceso. */
export const sesionVencida: HttpInterceptorFn = (peticion, siguiente) => {
  const sesion = inject(Sesion);
  const router = inject(Router);
  return siguiente(peticion).pipe(
    catchError((error: unknown) => {
      const esDeLaSesion = peticion.url.endsWith('/me') || peticion.url.includes('/auth/');
      if (error instanceof HttpErrorResponse && error.status === 401 && !esDeLaSesion) {
        sesion.olvidar();
        void router.navigateByUrl('/acceso');
      }
      return throwError(() => error);
    }),
  );
};
