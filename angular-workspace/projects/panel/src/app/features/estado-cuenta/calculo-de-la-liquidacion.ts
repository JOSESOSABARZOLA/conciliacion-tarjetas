import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Dinero, SumasDeLiquidacion } from '../../core/api/contrato';
import { Importe } from '../../shared/importe/importe';
import { Ayuda } from '../../shared/ayuda/ayuda';

/**
 * Cómo se llega del total de los vales a lo que debe llegar al banco (AP-286; UXI-07): cada cifra, tal como la manda el
 * servidor, con el signo de la operación delante. **El panel no suma ni comprueba.** Sirve para una liquidación y para el
 * total del corte. En la fila desplegada, las cifras van una al lado de otra, en las mismas columnas en todas las filas,
 * para compararlas; en «Elegir el pago», en cuadrícula, y en el panel lateral, una debajo de otra.
 */
@Component({
  selector: 'conc-calculo-de-la-liquidacion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Ayuda, Importe],
  host: { '[class]': 'forma()' },
  template: `
    <dl class="calculo">
      @if (digitos()) {
        <div>
          <dt>
            5 dígitos
            @if (conAyuda()) {
              <conc-ayuda termino="5 dígitos" texto="Los 5 últimos dígitos, los que el banco pone en el concepto del crédito" />
            }
          </dt>
          <dd class="mono">{{ digitos() }}</dd>
        </div>
      }
      <div>
        <dt>
          Vales
          @if (conAyuda()) {
            <conc-ayuda termino="la cuenta de vales" texto="Los de la liquidación, sin los rechazados ni los anulados" />
          }
        </dt>
        <dd class="numero">{{ sumas().vales }}</dd>
      </div>
      <div>
        <dt>
          Total del vale
          @if (conAyuda()) {
            <conc-ayuda termino="el total del vale" texto="La comisión más el valor a pagar del liquidador" />
          }
        </dt>
        <dd><conc-importe [valor]="sumas().totalVale" [moneda]="false" /></dd>
      </div>
      <div>
        <dt><span class="operacion">−</span> Comisión</dt>
        <dd><conc-importe [valor]="sumas().comision" [moneda]="false" /></dd>
      </div>
      <div class="igual">
        <dt><span class="operacion">=</span> Valor a pagar del liquidador</dt>
        <dd><conc-importe [valor]="sumas().valorPago" [moneda]="false" /></dd>
      </div>
      <div>
        <dt><span class="operacion">−</span> Retención de IVA</dt>
        <dd><conc-importe [valor]="sumas().retencionIva" [moneda]="false" /></dd>
      </div>
      <div>
        <dt><span class="operacion">−</span> Retención de renta</dt>
        <dd><conc-importe [valor]="sumas().retencionRenta" [moneda]="false" /></dd>
      </div>
      <div class="igual">
        <dt>
          <span class="operacion">=</span> Valor a pagar
          @if (conAyuda()) {
            <conc-ayuda termino="el valor a pagar" texto="Lo que debe llegar al banco" />
          }
        </dt>
        <dd><conc-importe [valor]="valorAPagar()" [moneda]="false" /></dd>
      </div>
    </dl>
  `,
  styles: `
    @use 'puntos-de-corte' as pc;

    .calculo {
      margin: 0;
    }
    .calculo > div {
      display: flex;
      align-items: baseline;
      justify-content: space-between;
      gap: var(--conc-espacio-4);
      padding: var(--conc-espacio-1) 0;
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
    }
    .calculo > div:first-child {
      border-top: 0;
    }
    dt {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    dd {
      margin: 0;
      font-variant-numeric: tabular-nums;
    }
    .operacion {
      display: inline-block;
      min-width: 0.75em;
    }
    .igual dt,
    .igual dd {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-texto);
    }
    /* Desplegado bajo su fila: en columnas del mismo ancho en todas las filas */
    :host(.fila) .calculo {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2) var(--conc-espacio-5);
      padding: var(--conc-espacio-2) 0;
    }
    :host(.cuadricula) .calculo {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(11.5rem, 100%), 1fr));
      gap: var(--conc-espacio-2) var(--conc-espacio-4);
      margin-top: var(--conc-espacio-2);
    }
    :host(:not(.lista)) .calculo > div {
      flex-direction: column;
      gap: 0;
      min-width: 6.5rem;
      padding: 0;
      border: 0;
    }
    @include pc.hasta(pc.$medio) {
      :host(.cuadricula) .calculo {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
  `,
})
export class CalculoDeLaLiquidacion {
  readonly sumas = input.required<SumasDeLiquidacion>();
  readonly valorAPagar = input.required<Dinero>();
  /** Los 5 últimos dígitos de la liquidación; sin ellos en el total del corte. */
  readonly digitos = input<string | null>(null);
  /** Con cada término explicado; se quita cuando el cálculo se repite en todas las filas de una tabla. */
  readonly conAyuda = input(true);
  readonly forma = input<'lista' | 'fila' | 'cuadricula'>('lista');
}
