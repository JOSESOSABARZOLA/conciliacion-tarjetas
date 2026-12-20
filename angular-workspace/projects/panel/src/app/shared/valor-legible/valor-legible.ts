import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

type Forma =
  | { tipo: 'vacio' }
  | { tipo: 'texto'; texto: string }
  | { tipo: 'lista'; elementos: readonly unknown[] }
  | { tipo: 'objeto'; campos: readonly [string, unknown][] };

/**
 * Un valor de configuración en listas en lugar de JSON (plan de la iteración 2, 1.14): un texto o un número tal cual,
 * un sí o un no, una lista con viñetas y un objeto con cada clave y su valor, anidados. Las claves se muestran como
 * vienen del pack: el panel no las traduce (I2-D13).
 */
@Component({
  selector: 'conc-valor-legible',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let f = forma();
    @switch (f.tipo) {
      @case ('vacio') {
        <span class="texto-secundario">—</span>
      }
      @case ('texto') {
        <span class="texto">{{ f.texto }}</span>
      }
      @case ('lista') {
        <ul class="lista">
          @for (elemento of f.elementos; track $index) {
            <li><conc-valor-legible [valor]="elemento" /></li>
          }
        </ul>
      }
      @case ('objeto') {
        <dl class="objeto">
          @for (campo of f.campos; track campo[0]) {
            <div>
              <dt>{{ campo[0] }}</dt>
              <dd><conc-valor-legible [valor]="campo[1]" /></dd>
            </div>
          }
        </dl>
      }
    }
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .texto {
      overflow-wrap: anywhere;
    }
    .lista {
      margin: 0;
      padding-left: var(--conc-espacio-4);
    }
    .objeto {
      margin: 0;
    }
    .objeto > div {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--conc-espacio-2);
    }
    dt {
      font-family: var(--conc-mono);
      font-size: var(--conc-tamano-leyenda);
      color: var(--conc-texto-secundario);
    }
    dt::after {
      content: ':';
    }
    dd {
      margin: 0;
      min-width: 0;
    }
  `,
})
export class ValorLegible {
  readonly valor = input.required<unknown>();

  protected readonly forma = computed<Forma>(() => formaDe(this.valor()));
}

function formaDe(valor: unknown): Forma {
  if (valor === null || valor === undefined || valor === '') {
    return { tipo: 'vacio' };
  }
  if (Array.isArray(valor)) {
    return valor.length === 0 ? { tipo: 'vacio' } : { tipo: 'lista', elementos: valor };
  }
  if (typeof valor === 'object') {
    const campos = Object.entries(valor as Record<string, unknown>);
    return campos.length === 0 ? { tipo: 'vacio' } : { tipo: 'objeto', campos };
  }
  if (typeof valor === 'boolean') {
    return { tipo: 'texto', texto: valor ? 'Sí' : 'No' };
  }
  return { tipo: 'texto', texto: String(valor) };
}
