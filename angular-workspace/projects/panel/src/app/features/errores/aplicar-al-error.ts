import { firstValueFrom } from 'rxjs';
import { AccionDeError, ImporteAlErp } from '../../core/api/contrato';
import { ErroresApi } from '../../core/api/errores-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { importesLegibles } from '../../shared/formato/formatos';

/**
 * Una decisión sobre un solo error, desde su rastro. Devuelve nulo si se aplicó; si no, por qué: la API responde 200 aunque
 * no la aplique y lo dice en `rechazados`, así que las dos formas de fallar se explican igual, dentro del paso.
 */
export async function aplicarAlError(
  api: ErroresApi,
  errorId: number,
  accion: AccionDeError,
  justificacion: string,
  importeAlErp: ImporteAlErp | null = null,
): Promise<Diagnostico | null> {
  try {
    const { rechazados } = await firstValueFrom(api.aplicar([errorId], accion, justificacion, importeAlErp));
    const rechazo = rechazados.find((uno) => uno.errorId === errorId);
    return rechazo
      ? {
          quePaso: importesLegibles(rechazo.quePaso) ?? rechazo.quePaso,
          porQue: importesLegibles(rechazo.porQue),
          queHacer: 'Lo que escribió sigue aquí. Revise el error y vuelva a intentarlo, o pulse «Cancelar».',
          detalles: [],
        }
      : null;
  } catch (error) {
    return diagnosticoDe(error);
  }
}
