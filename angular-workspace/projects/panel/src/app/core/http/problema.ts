import { HttpErrorResponse } from '@angular/common/http';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { importesLegibles } from '../../shared/formato/formatos';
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
    // Los importes de las frases del backend, con el formato del panel (UXQ-07)
    return importesLegibles([problema.quePaso, ...detalles].join(' · '));
  }
  return `El servidor respondió ${error.status}.`;
}

/**
 * El error de la API como tarjeta de diagnóstico (CUI-11): qué pasó, por qué y qué hacer, como los manda el servidor
 * (RFC 9457 con los campos del contrato); lo técnico, aparte.
 */
export function diagnosticoDe(error: unknown): Diagnostico {
  if (!(error instanceof HttpErrorResponse)) {
    return { quePaso: 'Ocurrió un error inesperado.', porQue: null, queHacer: 'Vuelva a intentarlo.', detalles: [] };
  }
  if (error.status === 0) {
    return {
      quePaso: 'No hay conexión con el servidor.',
      porQue: null,
      queHacer: 'Compruebe que el servidor está en marcha y vuelva a intentarlo.',
      detalles: [],
    };
  }
  const problema = error.error as Partial<Problema> | null;
  const detalles = [`Estado HTTP ${error.status}`];
  if (problema?.codigo) {
    detalles.push(`Código ${problema.codigo}`);
  }
  (problema?.detalles ?? []).forEach((detalle) => detalles.push(`${detalle.campo}: ${detalle.mensaje}`));
  const peticion = error.headers?.get('X-Request-Id');
  if (peticion) {
    detalles.push(`Petición ${peticion}`);
  }
  return {
    // Los importes de las frases del backend, con el formato del panel (UXQ-07); los datos técnicos, tal cual
    quePaso: typeof problema?.quePaso === 'string' ? importesLegibles(problema.quePaso) : `El servidor respondió ${error.status}.`,
    porQue: importesLegibles(problema?.porQue),
    queHacer: importesLegibles(problema?.queHacer),
    detalles,
  };
}

