import { effect, inject, Injectable, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { ActivatedRouteSnapshot, RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { nombreDelCorte } from '../../shared/formato/formatos';
import { CorteConocido, CortesConocidos } from './cortes-conocidos';

/** El nombre de la aplicación, al final de todo título. */
export const NOMBRE_DE_LA_APLICACION = 'Conciliación de tarjetas';

/**
 * El título de la pestaña del navegador (NAV-6; UXA-04): «Pantalla · Liquidador · corte del 12 al 16-nov-2026 ·
 * Conciliación de tarjetas». En una pantalla de un corte, el liquidador y las fechas llegan del servidor un momento
 * después: mientras tanto, el título va sin ellos y se completa cuando llegan.
 */
export function tituloDeLaPagina(pantalla: string | undefined, corte: CorteConocido | undefined): string {
  // Las fechas de sus vales, no la semana calculada (AP-442): «corte del 12 al 26-nov-2026» o «corte por preparar»
  const partes = [pantalla, corte?.liquidador, corte && minuscula(nombreDelCorte(corte))];
  return [...partes.filter((parte): parte is string => !!parte), NOMBRE_DE_LA_APLICACION].join(' · ');
}

function minuscula(texto: string): string {
  return texto.charAt(0).toLowerCase() + texto.slice(1);
}

@Injectable({ providedIn: 'root' })
export class TituloDeLaPagina extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly cortes = inject(CortesConocidos);
  private readonly actual = signal<{ pantalla: string | undefined; corteId: string | null } | null>(null);

  constructor() {
    super();
    effect(() => {
      const actual = this.actual();
      if (actual) {
        this.title.setTitle(tituloDeLaPagina(actual.pantalla, this.cortes.delCorte(actual.corteId)));
      }
    });
  }

  override updateTitle(estado: RouterStateSnapshot): void {
    let ruta: ActivatedRouteSnapshot = estado.root;
    while (ruta.firstChild) {
      ruta = ruta.firstChild;
    }
    const corteId = ruta.paramMap.get('corteId');
    if (corteId) {
      this.cortes.pedir(corteId);
    }
    this.actual.set({ pantalla: this.buildTitle(estado), corteId });
  }
}
