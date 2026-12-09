import { Injectable, signal } from '@angular/core';

const CLAVE = 'conc.corte-reciente';

/**
 * El último corte que se abrió en esta pestaña, para que las entradas del menú de un corte lleven a él (AP-313). Vive en
 * `sessionStorage`: si el navegador no lo deja usar, queda solo en memoria y el menú lleva a «Cortes y corridas».
 */
@Injectable({ providedIn: 'root' })
export class CorteReciente {
  private readonly actual = signal<string | null>(leer());
  readonly corteId = this.actual.asReadonly();

  recordar(corteId: string): void {
    if (corteId === this.actual()) {
      return;
    }
    this.actual.set(corteId);
    try {
      sessionStorage.setItem(CLAVE, corteId);
    } catch {
      // Sin almacenamiento: queda en memoria.
    }
  }

  olvidar(): void {
    this.actual.set(null);
    try {
      sessionStorage.removeItem(CLAVE);
    } catch {
      // Sin almacenamiento: no hay nada que borrar.
    }
  }
}

function leer(): string | null {
  try {
    return sessionStorage.getItem(CLAVE);
  } catch {
    return null;
  }
}
