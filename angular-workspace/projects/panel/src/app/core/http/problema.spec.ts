import { HttpErrorResponse } from '@angular/common/http';
import { mensajeDeError } from './problema';

describe('mensajeDeError', () => {
  it('muestra qué pasó y los campos que fallaron, nunca el código', () => {
    const error = new HttpErrorResponse({
      status: 400,
      error: { status: 400, codigo: 'PETICION_INVALIDA', quePaso: 'La petición no es válida', detalles: [{ campo: 'bancoId', mensaje: 'es obligatorio' }] },
    });
    expect(mensajeDeError(error)).toBe('La petición no es válida · bancoId: es obligatorio');
  });

  it('distingue la falta de conexión', () => {
    expect(mensajeDeError(new HttpErrorResponse({ status: 0 }))).toBe('No hay conexión con el servidor.');
  });
});
