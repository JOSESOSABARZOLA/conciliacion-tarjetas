import { HttpErrorResponse } from '@angular/common/http';
import { Problema } from '../api/contrato';

/** El texto para la persona de un error de la API: qué pasó y, si los hay, los campos que fallaron. */
export function mensajeDeError(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'Ocurrió un error inesperado.';
  }
  if (error.status === 0) {
    return 'No hay conexión con el servidor.';
  }
  const problema = error.error as Partial<Problema> | null;
  if (problema && typeof problema.quePaso === 'string') {
    const detalles = (problema.detalles ?? []).map((detalle) => `${detalle.campo}: ${detalle.mensaje}`);
    return [problema.quePaso, ...detalles].join(' · ');
  }
  return `El servidor respondió ${error.status}.`;
}
