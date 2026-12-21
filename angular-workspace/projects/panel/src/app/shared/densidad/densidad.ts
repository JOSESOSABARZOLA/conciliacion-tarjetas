import { ChangeDetectionStrategy, Component, inject, Injectable, signal } from '@angular/core';

const CLAVE = 'conc.densidad';

/**
 * UXM-11: la densidad de las listas largas (vales, errores y auditoría), la misma en las tres. Dura lo que la pestaña del
 * navegador, en `sessionStorage`, y no se guarda en el servidor; si el navegador no lo deja usar, queda en memoria.
 */
@Injectable({ providedIn: 'root' })
export class DensidadDeTablas {
  private readonly actual = signal(leer());
  /** Filas de 32 px (`.tabla--compacta`) en lugar de las de 40. */
  readonly compacta = this.actual.asReadonly();

  elegir(compacta: boolean): void {
    this.actual.set(compacta);
    try {
      sessionStorage.setItem(CLAVE, compacta ? 'compacta' : 'comoda');
    } catch {
      // Sin almacenamiento: queda en memoria.
    }
  }
}

function leer(): boolean {
  try {
    return sessionStorage.getItem(CLAVE) === 'compacta';
  } catch {
    return false;
  }
}

/** El conmutador «Cómoda / Compacta» de una lista larga (UXM-11), con `aria-pressed` en cada opción. */
@Component({
  selector: 'conc-densidad',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="conmutador" role="group" aria-label="Densidad de la tabla">
      <button type="button" [attr.aria-pressed]="!densidad.compacta()" (click)="densidad.elegir(false)">Cómoda</button>
      <button type="button" [attr.aria-pressed]="densidad.compacta()" (click)="densidad.elegir(true)">Compacta</button>
    </div>
  `,
  styles: `
    .conmutador {
      display: inline-flex;
      border: var(--conc-borde-ancho) solid var(--conc-borde-control);
      border-radius: var(--conc-radio-control);
      background: var(--conc-superficie);
    }
    button {
      min-height: calc(var(--conc-alto-control) - 2 * var(--conc-borde-ancho));
      padding: 0 var(--conc-espacio-3);
      border: 0;
      background: none;
      font: var(--conc-tipo-ayuda);
      font-weight: var(--conc-peso-dato);
      color: var(--conc-texto);
      cursor: pointer;
    }
    button:first-child {
      border-radius: var(--conc-radio-control) 0 0 var(--conc-radio-control);
    }
    button + button {
      border-left: var(--conc-borde-ancho) solid var(--conc-borde-control);
      border-radius: 0 var(--conc-radio-control) var(--conc-radio-control) 0;
    }
    button:hover {
      background: var(--conc-fila-hover);
    }
    button[aria-pressed='true'] {
      font-weight: var(--conc-peso-semi);
      background: var(--conc-marca-suave);
    }
  `,
})
export class Densidad {
  protected readonly densidad = inject(DensidadDeTablas);
}
