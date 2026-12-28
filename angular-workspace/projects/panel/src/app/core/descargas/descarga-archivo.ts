import { HttpClient, HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { DOCUMENT, inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/**
 * Descarga un archivo de la API con la sesión y su nombre, y deja que la pantalla explique un error en lugar de que el
 * navegador muestre la respuesta tal cual (FRONTEND_COMPONENT_DESIGN §5.1, AP-057; UXA-21; UX-04 UXT-09). Nunca
 * transforma los bytes: el archivo para el ERP se entrega como lo generó el servidor.
 */
@Injectable({ providedIn: 'root' })
export class DescargaArchivoService {
  private readonly http = inject(HttpClient);
  private readonly documento = inject(DOCUMENT);

  /** Si el servidor responde con un error, lo lanza con su explicación: la pantalla lo muestra con `diagnosticoDe()`. */
  async descargar(url: string, nombrePorOmision: string): Promise<void> {
    const respuesta = await firstValueFrom(this.http.get(url, { responseType: 'blob', observe: 'response' })).catch(
      async (error: unknown) => {
        throw await conSuExplicacion(error);
      },
    );
    const nombre = nombreDelArchivo(respuesta) ?? nombrePorOmision;
    const enlace = this.documento.createElement('a');
    const direccion = URL.createObjectURL(respuesta.body ?? new Blob());
    try {
      enlace.href = direccion;
      enlace.download = nombre;
      enlace.rel = 'noopener';
      this.documento.body.appendChild(enlace);
      enlace.click();
    } finally {
      enlace.remove();
      URL.revokeObjectURL(direccion);
    }
  }
}

/**
 * Al pedir bytes, el cuerpo de un error también llega como bytes: se lee para no perder el motivo del servidor (RFC
 * 9457), que si no quedaría en una frase general. Lo que no es JSON se deja como estaba.
 */
async function conSuExplicacion(error: unknown): Promise<unknown> {
  if (!(error instanceof HttpErrorResponse) || !(error.error instanceof Blob)) {
    return error;
  }
  let cuerpo: unknown = null;
  try {
    cuerpo = JSON.parse(await error.error.text());
  } catch {
    // Sin cuerpo que entender: queda la explicación por el estado
  }
  return new HttpErrorResponse({
    error: cuerpo,
    headers: error.headers,
    status: error.status,
    statusText: error.statusText,
    url: error.url ?? undefined,
  });
}

/** El nombre de `Content-Disposition`: `filename*` (RFC 5987) antes que `filename`. Sin rutas: solo el nombre. */
export function nombreDelArchivo(respuesta: HttpResponse<unknown>): string | null {
  const cabecera = respuesta.headers.get('Content-Disposition');
  if (!cabecera) {
    return null;
  }
  const extendido = /filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/.exec(cabecera)?.[1];
  let nombre: string | null = null;
  if (extendido) {
    try {
      nombre = decodeURIComponent(extendido.trim());
    } catch {
      nombre = null;
    }
  }
  nombre ??= /filename\s*=\s*"?([^";]+)"?/.exec(cabecera)?.[1]?.trim() ?? null;
  const sinRuta = nombre?.split(/[\\/]/).at(-1)?.trim();
  return sinRuta ? sinRuta : null;
}
