import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { diagnosticoDe, mensajeDeError } from './problema';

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

describe('diagnosticoDe (CUI-11)', () => {
  it('trae qué pasó, por qué y qué hacer del servidor, y deja aparte el estado, el código y la petición', () => {
    const error = new HttpErrorResponse({
      status: 409,
      headers: new HttpHeaders({ 'X-Request-Id': 'abc-123' }),
      error: {
        status: 409,
        codigo: 'TRANSICION_INVALIDA',
        quePaso: 'La exportación está anulada',
        porQue: 'EST-07 no permite el cambio',
        queHacer: 'Genere un archivo nuevo',
      },
    });
    expect(diagnosticoDe(error)).toEqual({
      quePaso: 'La exportación está anulada',
      porQue: 'EST-07 no permite el cambio',
      queHacer: 'Genere un archivo nuevo',
      detalles: ['Estado HTTP 409', 'Código TRANSICION_INVALIDA', 'Petición abc-123'],
    });
  });

  it('sin conexión, dice qué comprobar', () => {
    expect(diagnosticoDe(new HttpErrorResponse({ status: 0 })).quePaso).toBe('No hay conexión con el servidor.');
  });
});
