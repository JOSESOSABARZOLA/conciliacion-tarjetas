import { HttpClient, HttpResponse } from '@angular/common/http';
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

  /** Si el servidor responde con un error, lo lanza: la pantalla lo muestra con `diagnosticoDe()`. */
  async descargar(url: string, nombrePorOmision: string): Promise<void> {
    const respuesta = await firstValueFrom(this.http.get(url, { responseType: 'blob', observe: 'response' }));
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
