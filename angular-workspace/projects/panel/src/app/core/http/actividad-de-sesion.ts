import { HttpErrorResponse, HttpEventType, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { tap } from 'rxjs';
import { API } from '../api/ruta';
import { AvisoDeSesion } from '../sesion/aviso-de-sesion';

/**
 * Cada respuesta de la API reinicia la cuenta de la sesión en el servidor: se anota para el aviso de sesión (UXC-32).
 * No cuentan un 401, que es justamente que no hay sesión, ni un fallo de red, que no llegó al servidor.
 */
export const actividadDeSesion: HttpInterceptorFn = (peticion, siguiente) => {
  if (!peticion.url.startsWith(API)) {
    return siguiente(peticion);
  }
  const aviso = inject(AvisoDeSesion);
  return siguiente(peticion).pipe(
    tap({
      next: (evento) => {
        if (evento.type === HttpEventType.Response) {
          aviso.registrarActividad();
        }
      },
      error: (error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status > 0 && error.status !== 401) {
          aviso.registrarActividad();
        }
      },
    }),
  );
};
