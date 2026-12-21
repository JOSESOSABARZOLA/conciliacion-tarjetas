import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { formatearImporte } from '../formato/formatos';
import { Icono } from '../icono/icono';

/** Cómo se muestra el importe: uno cualquiera, una diferencia o un total. */
export type ModoDeImporte = 'importe' | 'diferencia' | 'total';

/** El signo menos tipográfico, no el guion: se lee y se alinea como el de los demás importes. */
const MENOS = '\u2212';

/**
 * UXC-33 (N-02, AP-472): un importe con el formato del panel (DESIGN.md, Tablas financieras). **No calcula:** da formato
 * con `formatearImporte` a lo que llega del servidor, también a la diferencia, cuyo sentido dice el encabezado de la
 * columna o el contrato («liquidador − ERP», «acreditado − esperado»).
 * - `importe`: dígitos tabulares, a la derecha de su celda.
 * - `diferencia`: con signo, icono y palabra, porque el color nunca es la única señal (WCAG 1.4.1): «−45,10 de menos»
 *   en Peligro; «+45,10 de más», también en Peligro, porque no cuadra; un cero va en texto secundario, sin color.
 * - `total`: en el paso Dato, para un pie de totales que trae el contrato. El panel no suma.
 * Sin `moneda`, la moneda va en el encabezado de la columna y no se repite en cada fila.
 */
@Component({
  selector: 'conc-importe',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    @let partes = formato();
    @if (partes.signo !== 0) {
      <conc-icono [nombre]="partes.signo > 0 ? 'mas' : 'menos'" />
    }
    <span class="cifra">{{ partes.cifra }}</span>
    @if (partes.palabra) {
      <!-- El espacio, para el lector de pantalla y al copiar; en pantalla separa el gap -->
      {{ ' ' }}<span class="palabra">{{ partes.palabra }}</span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      justify-content: flex-end;
      gap: var(--conc-espacio-1);
      vertical-align: middle;
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
    :host(.importe--total) {
      font: var(--conc-tipo-dato);
      font-variant-numeric: tabular-nums;
    }
    :host(.importe--no-cuadra) {
      color: var(--conc-peligro);
    }
    :host(.importe--cero) {
      color: var(--conc-texto-secundario);
    }
    conc-icono {
      flex: none;
    }
  `,
  host: {
    '[class.importe--total]': "modo() === 'total'",
    '[class.importe--no-cuadra]': "modo() === 'diferencia' && formato().signo !== 0",
    '[class.importe--cero]': "modo() === 'diferencia' && formato().signo === 0 && formato().conValor",
  },
})
export class Importe {
  /** El importe tal como lo manda el servidor: «-45.10». Nulo si no lo hay. */
  readonly valor = input.required<string | null | undefined>();
  /** Con la moneda delante, o sin ella si la lleva el encabezado de la columna. */
  readonly moneda = input(true);
  readonly modo = input<ModoDeImporte>('importe');

  protected readonly formato = computed(() => {
    const texto = formatearImporte(this.valor());
    const conValor = /\d/.test(texto);
    const sinMoneda = this.moneda() ? texto : texto.replace(/^USD /, '');
    if (this.modo() !== 'diferencia' || !conValor) {
      return { cifra: sinMoneda, signo: 0, palabra: '', conValor };
    }
    const negativo = sinMoneda.includes('-');
    const cero = !/[1-9]/.test(sinMoneda);
    if (cero) {
      return { cifra: sinMoneda.replace('-', ''), signo: 0, palabra: '', conValor };
    }
    const cifra = negativo ? sinMoneda.replace('-', MENOS) : sinMoneda.replace(/(\d)/, '+$1');
    return { cifra, signo: negativo ? -1 : 1, palabra: negativo ? 'de menos' : 'de más', conValor };
  });
}
