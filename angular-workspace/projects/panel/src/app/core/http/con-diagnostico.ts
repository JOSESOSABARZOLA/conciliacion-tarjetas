import { firstValueFrom, Observable } from 'rxjs';
import { diagnosticoDe } from './problema';

/** La respuesta de la API, o su diagnóstico como rechazo: lo que esperan las ventanas y los pasos que hacen la llamada. */
export async function conDiagnostico<T>(peticion: Observable<T>): Promise<T> {
  try {
    return await firstValueFrom(peticion);
  } catch (error) {
    throw diagnosticoDe(error);
  }
}
