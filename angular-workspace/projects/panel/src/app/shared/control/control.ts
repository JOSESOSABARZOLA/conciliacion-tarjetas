import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Icono } from '../icono/icono';
import { Importe } from '../importe/importe';

/** Una cifra del control, ya formateada, con su etiqueta y una ayuda breve. */
export interface CifraDelControl {
  etiqueta: string;
  valor: string;
  /** Si es una diferencia, tal como la manda el servidor: se muestra con signo, icono y palabra (F24, AP-489). */
  diferencia?: string | null;
  detalle?: string | null;
  /** La cifra que no cuadra, si el servidor lo dice: se destaca con texto, no solo con color. */
  destacada?: boolean;
}

/**
 * UXC-25 (CUI-07): el control de una pantalla, la ecuación del corte, del estado de cuenta o del archivo para el ERP,
 * con las cifras del servidor y su veredicto en texto e icono (UX-03 01 §3; RNF-075). **Se muestra siempre, también
 * cuando cuadra.** El veredicto lo da el servidor: el panel no suma ni compara.
 */
@Component({
  selector: 'conc-control',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, Importe],
  host: { '[class.incrustado]': 'incrustado()' },
  template: `
    <section class="control" [attr.aria-label]="titulo()">
      <header class="cabecera-del-control">
        @if (encabezado() === 3) {
          <h3 class="titulo-seccion">{{ titulo() }}</h3>
        } @else {
          <h2 class="titulo-seccion">{{ titulo() }}</h2>
        }
        <p class="veredicto" [class.cuadra]="cuadra()" [class.no-cuadra]="!cuadra()">
          <conc-icono [nombre]="cuadra() ? 'verificacion' : 'exclamacion'" />
          <span>{{ veredicto() }}</span>
        </p>
      </header>
      <dl class="cifras">
        @for (cifra of cifras(); track cifra.etiqueta) {
          <div class="cifra" [class.destacada]="cifra.destacada">
            <dt>{{ cifra.etiqueta }}</dt>
            @if (cifra.diferencia) {
              <dd class="valor"><conc-importe [valor]="cifra.diferencia" modo="diferencia" /></dd>
            } @else {
              <dd class="valor">{{ cifra.valor }}</dd>
            }
            @if (cifra.detalle) {
              <dd class="detalle">{{ cifra.detalle }}</dd>
            }
          </div>
        }
      </dl>
    </section>
  `,
  styles: `
    .control {
      padding: var(--conc-espacio-5) var(--conc-espacio-6);
      border: var(--conc-borde-ancho) solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
      background: var(--conc-superficie);
    }
    /* Dentro de una sección con su propio marco: sin otro marco encima (sin tarjetas anidadas) */
    :host(.incrustado) .control {
      padding: 0;
      border: 0;
      background: none;
    }
    .cabecera-del-control {
      display: flex;
      flex-wrap: wrap;
      /* Al centro y no a la línea base: la del veredicto sería la del icono, que va primero, y lo subiría */
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2) var(--conc-espacio-4);
      margin-bottom: var(--conc-espacio-4);
    }
    .veredicto {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      margin: 0;
    }
    .cifras {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(12rem, 100%), 1fr));
      gap: var(--conc-espacio-4);
      margin: 0;
    }
    .cifra dt {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .cifra dd {
      margin: 0;
    }
    .valor {
      font: var(--conc-tipo-titulo-dialogo);
      font-weight: var(--conc-peso-fuerte);
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    /* La diferencia no cabe siempre en su columna: su palabra baja de línea antes de salirse de la tarjeta (M03) */
    .valor conc-importe {
      flex-wrap: wrap;
      justify-content: flex-start;
      max-width: 100%;
      row-gap: 0;
    }
    .destacada .valor {
      color: var(--conc-peligro);
    }
    .detalle {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
  `,
})
export class Control {
  readonly titulo = input.required<string>();
  readonly cifras = input.required<readonly CifraDelControl[]>();
  /** El veredicto del servidor (`ecuacionOk`, `cuadra`). */
  readonly cuadra = input.required<boolean>();
  /** El veredicto en palabras: «Cuadra» o «No cuadra: lo acreditado no es igual al valor a pagar». */
  readonly veredicto = input.required<string>();
  /** El nivel de su título: 3 si va dentro de otra sección con su propio título. */
  readonly encabezado = input<2 | 3>(2);
  /** Sin marco propio, para ir dentro de una sección que ya lo tiene (F5 del UX-07, AP-454). */
  readonly incrustado = input(false);
}
