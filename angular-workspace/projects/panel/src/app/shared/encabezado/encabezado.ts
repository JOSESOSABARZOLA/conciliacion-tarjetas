import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * El encabezado de una pantalla (rediseño, plan §6): un solo h1, con un sobretítulo o una línea de contexto, las
 * etiquetas de estado a su lado y la zona de acciones a la derecha. Las migas las pone el marco.
 *
 * Zonas por proyección de contenido: `[conc-estados]` (etiquetas `conc-estado`), `[conc-contexto]` (un contexto con
 * enlaces o formato) y `[conc-acciones]` (una acción principal, como mucho dos secundarias y «Más acciones»).
 */
@Component({
  selector: 'conc-encabezado',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="encabezado-de-pantalla">
      <div class="textos">
        @if (sobretitulo()) {
          <p class="sobretitulo">{{ sobretitulo() }}</p>
        }
        <div class="titulo-y-estados">
          <h1 class="encabezado">{{ titulo() }}</h1>
          <div class="estados"><ng-content select="[conc-estados]" /></div>
        </div>
        @if (contexto()) {
          <p class="contexto">{{ contexto() }}</p>
        }
        <ng-content select="[conc-contexto]" />
      </div>
      <div class="acciones-de-pantalla"><ng-content select="[conc-acciones]" /></div>
    </header>
  `,
  styles: `
    :host {
      display: block;
      margin-bottom: var(--conc-espacio-6);
    }
    .encabezado-de-pantalla {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-end;
      justify-content: space-between;
      gap: var(--conc-espacio-4);
    }
    .textos {
      min-width: 0;
      flex: 1 1 24rem;
    }
    .sobretitulo,
    .contexto {
      margin: 0;
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      color: var(--conc-texto-secundario);
    }
    .sobretitulo {
      margin-bottom: var(--conc-espacio-1);
      font-size: var(--conc-tamano-ayuda);
      font-weight: var(--conc-peso-dato);
    }
    .contexto {
      margin-top: var(--conc-espacio-1);
    }
    .titulo-y-estados {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .estados {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
    }
    .estados:empty {
      display: none;
    }
    .acciones-de-pantalla {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .acciones-de-pantalla:empty {
      display: none;
    }
  `,
})
export class Encabezado {
  readonly titulo = input.required<string>();
  readonly sobretitulo = input<string | null>(null);
  readonly contexto = input<string | null>(null);
}
