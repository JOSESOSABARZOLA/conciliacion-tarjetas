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

describe('Importes en los errores de la API (UXQ-07)', () => {
  it('CP-RNF075-13 muestra los importes de qué pasó, por qué y qué hacer con el formato del panel; lo técnico, tal cual', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        status: 409,
        codigo: 'JUSTIFICACION_OBLIGATORIA',
        quePaso: 'Lo elegido suma 1520.30 y se debía pagar 1500.00: la diferencia es 20.30. Escriba por qué la acepta',
        porQue: 'La diferencia es 20.30',
        queHacer: 'Escriba la justificación',
      },
    });
    const diagnostico = diagnosticoDe(error);
    expect(diagnostico.quePaso).toBe(
      'Lo elegido suma USD 1.520,30 y se debía pagar USD 1.500,00: la diferencia es USD 20,30. Escriba por qué la acepta',
    );
    expect(diagnostico.porQue).toBe('La diferencia es USD 20,30');
    expect(diagnostico.queHacer).toBe('Escriba la justificación');
    expect(diagnostico.detalles).toEqual(['Estado HTTP 409', 'Código JUSTIFICACION_OBLIGATORIA']);
    expect(mensajeDeError(error)).toContain('suma USD 1.520,30');
  });
});

describe('Respaldo sin cuerpo del servidor (F3, AP-476)', () => {
  it('CP-RNF070-201 sin explicación del servidor, dice qué pasó, por qué y qué hacer según el estado, sin el código; el código va a soporte', () => {
    const caida = diagnosticoDe(new HttpErrorResponse({ status: 502, error: '<html>Bad Gateway</html>' }));
    expect(caida).toEqual({
      quePaso: 'El servidor no pudo responder.',
      porQue: 'Falló algo en el servidor; lo que usted hizo no se perdió por eso.',
      queHacer: 'Vuelva a intentarlo en unos minutos. Si sigue igual, copie el detalle para soporte.',
      detalles: ['Estado HTTP 502'],
    });
    expect(diagnosticoDe(new HttpErrorResponse({ status: 403 })).quePaso).toBe('Su usuario no tiene permiso para esto.');
    expect(diagnosticoDe(new HttpErrorResponse({ status: 404 })).quePaso).toBe('No se encontró lo que pidió.');
    expect(diagnosticoDe(new HttpErrorResponse({ status: 409 })).quePaso).toBe('Los datos cambiaron mientras los veía.');
    expect(diagnosticoDe(new HttpErrorResponse({ status: 422 })).quePaso).toBe('El servidor no aceptó la petición.');
    expect(mensajeDeError(new HttpErrorResponse({ status: 500 }))).toBe('El servidor no pudo responder.');
    for (const estado of [400, 403, 404, 409, 500, 503]) {
      const { quePaso, porQue, queHacer } = diagnosticoDe(new HttpErrorResponse({ status: estado }));
      expect(`${quePaso} ${porQue ?? ''} ${queHacer}`).not.toMatch(/\d{3}/);
    }
  });
});

