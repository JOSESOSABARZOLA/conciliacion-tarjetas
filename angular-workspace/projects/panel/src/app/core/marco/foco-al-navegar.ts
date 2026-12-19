import { DOCUMENT, inject, Injectable } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { filter } from 'rxjs';

/** Cuántas veces y cada cuánto se busca el título: la pantalla lo pinta en cuanto carga su componente. */
const INTENTOS = 20;
const CADA_MS = 50;

/**
 * Tras navegar a otra pantalla, el foco va a su título (h1) para que el lector de pantalla lo anuncie y el teclado siga
 * desde ahí (UXK-13; NAV-6; UXA-04). No se mueve en la primera carga ni cuando solo cambian los filtros de la dirección,
 * ni si la persona ya puso el foco en otro sitio de la pantalla nueva.
 */
@Injectable({ providedIn: 'root' })
export class FocoAlNavegar {
  private readonly router = inject(Router);
  private readonly documento = inject(DOCUMENT);
  private caminoAnterior: string | null = null;
  private pendiente: ReturnType<typeof setTimeout> | null = null;

  iniciar(): void {
    this.router.events.pipe(filter((evento) => evento instanceof NavigationEnd)).subscribe((evento) => {
      const camino = evento.urlAfterRedirects.split(/[?#]/)[0];
      const anterior = this.caminoAnterior;
      this.caminoAnterior = camino;
      if (anterior !== null && anterior !== camino) {
        this.enfocarElTitulo(INTENTOS);
      }
    });
  }

  private enfocarElTitulo(intentos: number): void {
    if (this.pendiente !== null) {
      clearTimeout(this.pendiente);
    }
    this.pendiente = setTimeout(() => {
      this.pendiente = null;
      const titulo = this.documento.querySelector<HTMLElement>('main h1');
      const activo = this.documento.activeElement;
      const libre = !activo || activo === this.documento.body || !this.documento.querySelector('main')?.contains(activo);
      if (titulo && libre) {
        titulo.setAttribute('tabindex', '-1');
        titulo.focus({ preventScroll: true });
      } else if (!titulo && intentos > 1) {
        this.enfocarElTitulo(intentos - 1);
      }
    }, CADA_MS);
  }
}
