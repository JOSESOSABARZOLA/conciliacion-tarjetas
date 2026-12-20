import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { Icono } from '../icono/icono';

/** Una acción de una fila: su verbo y qué hace. */
export interface AccionDeFila {
  texto: string;
  ejecutar: () => void;
  deshabilitada?: boolean;
  destructiva?: boolean;
}

/**
 * Las acciones de una fila, al final (CUI-09; UI_DESIGN_GUIDELINES §5): hasta dos, como botones; más, en un menú
 * «Acciones» con el nombre de la fila para el lector de pantalla.
 */
@Component({
  selector: 'conc-acciones-de-fila',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatMenuModule, Icono],
  template: `
    @if (acciones().length <= 2) {
      @for (accion of acciones(); track accion.texto) {
        <button
          mat-button
          type="button"
          [disabled]="accion.deshabilitada"
          [class.destructiva]="accion.destructiva"
          (click)="accion.ejecutar()"
        >
          {{ accion.texto }}
        </button>
      }
    } @else {
      <button mat-button type="button" [matMenuTriggerFor]="menu" [attr.aria-label]="'Acciones de ' + fila()">
        <conc-icono nombre="mas-opciones" /> Acciones
      </button>
      <mat-menu #menu="matMenu">
        @for (accion of acciones(); track accion.texto) {
          <button
            mat-menu-item
            type="button"
            [disabled]="accion.deshabilitada"
            [class.destructiva]="accion.destructiva"
            (click)="accion.ejecutar()"
          >
            {{ accion.texto }}
          </button>
        }
      </mat-menu>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-1);
    }
    .destructiva {
      color: var(--conc-peligro);
    }
  `,
})
export class AccionesDeFila {
  readonly acciones = input.required<AccionDeFila[]>();
  /** El nombre de la fila, para el lector de pantalla: «Acciones de cxc-diners-….csv». */
  readonly fila = input('la fila');
}
