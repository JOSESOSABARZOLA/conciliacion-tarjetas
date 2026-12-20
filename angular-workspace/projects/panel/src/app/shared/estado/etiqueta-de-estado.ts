import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono } from '../icono/icono';
import { DominioDeEstado, estadoLegible } from './catalogo-de-estados';

/**
 * CUI-22: un estado con su icono, su texto y su color; el color nunca es la única señal (RNF-070). El código interno no
 * va en `title`, que no llega por teclado ni en pantallas táctiles (UXA-13): si hace falta, se muestra en el detalle.
 */
@Component({
  selector: 'conc-estado',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <span [class]="'estado estado--' + legible().rol">
      <conc-icono [nombre]="legible().icono" />
      <span>{{ legible().etiqueta }}</span>
    </span>
  `,
  styles: `
    .estado {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      min-height: 24px;
      padding: var(--conc-relleno-etiqueta);
      border-radius: var(--conc-radio-pildora);
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
      font-weight: 600;
      white-space: nowrap;
    }
    .estado conc-icono {
      font-size: var(--conc-tamano-cuerpo);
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
      color: var(--conc-peligro);
      background: var(--conc-peligro-contenedor);
    }
    .estado--informacion {
      color: var(--conc-informacion);
      background: var(--conc-informacion-contenedor);
    }
    .estado--neutro {
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
  `,
})
export class EtiquetaDeEstado {
  readonly dominio = input.required<DominioDeEstado>();
  readonly codigo = input.required<string>();

  protected readonly legible = computed(() => estadoLegible(this.dominio(), this.codigo()));
}
