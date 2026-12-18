import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { retry, throwError, timer } from 'rxjs';

/** Los fallos pasajeros: sin conexión, o el servidor o su proxy no responden por un momento (DEC-027). */
const PASAJEROS = new Set([0, 502, 503, 504]);
/** Dos reintentos, al cabo de 1 s y de 3 s (FRONTEND_COMPONENT_DESIGN §5.1, AP-057; UXD-24). */
export const ESPERAS_DEL_REINTENTO_MS = [1000, 3000] as const;

/**
 * Vuelve a pedir una consulta (GET) que falló por un motivo pasajero, para que un corte de red de un segundo no se
 * muestre como error. Nunca reintenta lo que cambia algo (POST, PATCH, DELETE) ni las subidas: repetirlo podría hacer
 * dos veces la misma acción.
 */
export const reintento: HttpInterceptorFn = (peticion, siguiente) => {
  if (peticion.method !== 'GET') {
    return siguiente(peticion);
  }
  return siguiente(peticion).pipe(
    retry({
      count: ESPERAS_DEL_REINTENTO_MS.length,
      delay: (error: unknown, intento: number) =>
        error instanceof HttpErrorResponse && PASAJEROS.has(error.status)
          ? timer(ESPERAS_DEL_REINTENTO_MS[intento - 1])
          : throwError(() => error),
    }),
  );
};
