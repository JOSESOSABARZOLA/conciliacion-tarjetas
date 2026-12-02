import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono } from '../icono/icono';
import { DominioDeEstado, estadoLegible } from './catalogo-de-estados';

/** CUI-22: un estado con su icono, su texto y su color; el color nunca es la única señal (RNF-070). */
@Component({
  selector: 'conc-estado',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <span [class]="'estado estado--' + legible().rol" [attr.title]="codigo()">
      <conc-icono [nombre]="legible().icono" />
      <span>{{ legible().etiqueta }}</span>
    </span>
  `,
  styles: `
    .estado {
      display: inline-flex;
      align-items: center;
      gap: 0.3rem;
      padding: 0.1rem 0.55rem 0.1rem 0.35rem;
      border-radius: 1rem;
      font: var(--mat-sys-label-large);
      white-space: nowrap;
    }
    .estado--exito {
      color: var(--conc-exito);
      background: var(--conc-exito-contenedor);
    }
    .estado--advertencia {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .estado--peligro {
      color: var(--mat-sys-on-error-container);
      background: var(--mat-sys-error-container);
    }
    .estado--informacion {
      color: var(--mat-sys-on-primary-container);
      background: var(--mat-sys-primary-container);
    }
    .estado--neutro {
      color: var(--mat-sys-on-surface-variant);
      background: var(--mat-sys-surface-container-high);
    }
  `,
})
export class EtiquetaDeEstado {
  readonly dominio = input.required<DominioDeEstado>();
  readonly codigo = input.required<string>();

  protected readonly legible = computed(() => estadoLegible(this.dominio(), this.codigo()));
}
