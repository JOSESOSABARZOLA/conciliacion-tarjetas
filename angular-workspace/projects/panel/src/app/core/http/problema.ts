import { HttpErrorResponse } from '@angular/common/http';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { importesLegibles } from '../../shared/formato/formatos';
import { Problema } from '../api/contrato';

/**
 * Cuando el servidor no explica el error (sin cuerpo RFC 9457, p. ej. una pasarela caída), el panel no enseña el código:
 * dice qué pasó, por qué y qué hacer según la familia del estado (F3 de la fase 04, AP-476). El código va al detalle
 * para soporte. No supone la causa concreta: solo lo que significa el estado.
 */
function respaldoPorEstado(estado: number): Pick<Diagnostico, 'quePaso' | 'porQue' | 'queHacer'> {
  if (estado === 403) {
    return {
      quePaso: 'Su usuario no tiene permiso para esto.',
      porQue: 'El servidor rechazó la petición por el rol con el que entró.',
      queHacer: 'Si necesita hacerlo, pida el permiso a quien administra los accesos.',
    };
  }
  if (estado === 404) {
    return {
      quePaso: 'No se encontró lo que pidió.',
      porQue: 'Puede que ya no exista o que la dirección no sea correcta.',
      queHacer: 'Vuelva a la lista y ábralo desde allí.',
    };
  }
  if (estado === 409) {
    return {
      quePaso: 'Los datos cambiaron mientras los veía.',
      porQue: 'Otra acción los modificó antes que la suya.',
      queHacer: 'Vuelva a intentarlo: se cargarán los datos actuales.',
    };
  }
  if (estado >= 500) {
    return {
      quePaso: 'El servidor no pudo responder.',
      // Sin prometer que nada se perdió: en un envío no se sabe (pasada final de la fase 05)
      porQue: 'El fallo es del servidor, no de lo que usted pidió.',
      queHacer: 'Vuelva a intentarlo en unos minutos. Si sigue igual, copie el detalle para soporte.',
    };
  }
  return {
    quePaso: 'El servidor no aceptó la petición.',
    porQue: null,
    queHacer: 'Vuelva a intentarlo. Si sigue igual, copie el detalle para soporte.',
  };
}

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
  return respaldoPorEstado(error.status).quePaso;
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
  if (typeof problema?.quePaso !== 'string') {
    return { ...respaldoPorEstado(error.status), detalles };
  }
  return {
    // Los importes de las frases del backend, con el formato del panel (UXQ-07); los datos técnicos, tal cual
    quePaso: importesLegibles(problema.quePaso),
    porQue: importesLegibles(problema.porQue),
    queHacer: importesLegibles(problema.queHacer),
    detalles,
  };
}

