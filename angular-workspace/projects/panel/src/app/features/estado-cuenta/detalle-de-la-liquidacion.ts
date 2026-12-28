import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LiquidacionContraEstadoDeCuenta, MovimientoDeEstadoDeCuenta } from '../../core/api/contrato';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { fechasDeLosVales } from '../../shared/formato/formatos';
import { Importe } from '../../shared/importe/importe';
import { CalculoDeLaLiquidacion } from './calculo-de-la-liquidacion';

/**
 * UXM-25: la liquidación y su movimiento bancario, en el panel lateral amplio, sin perder la lista. Solo muestra lo que
 * ya trajo el estado de cuenta: lo que debía llegar, lo que llegó, el cálculo y sus créditos. No pide nada más al
 * servidor ni suma nada.
 */
@Component({
  selector: 'conc-detalle-de-la-liquidacion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CalculoDeLaLiquidacion, EtiquetaDeEstado, FechaPipe, Importe],
  template: `
    @let liquidacion = linea();
    <dl class="franja">
      <div>
        <dt>Valor a pagar</dt>
        <dd><conc-importe [valor]="liquidacion.valorEsperado" /></dd>
      </div>
      <div>
        <dt>Acreditado</dt>
        <dd><conc-importe [valor]="acreditado()" /></dd>
      </div>
      <div>
        <dt>Diferencia</dt>
        <dd><conc-importe [valor]="liquidacion.diferencia" modo="diferencia" /></dd>
      </div>
      <div>
        <dt>Resultado</dt>
        <dd><conc-estado dominio="estado-cuenta" [codigo]="liquidacion.resultado" /></dd>
      </div>
    </dl>

    @if (!decidiendo()) {
    <section aria-labelledby="titulo-movimientos">
      <h3 id="titulo-movimientos" class="titulo-seccion">{{ tituloDeLosMovimientos() }}</h3>
      @if (movimientos().length === 0) {
        <p class="texto-secundario">Esta liquidación no tiene un movimiento bancario asignado.</p>
      } @else {
        <div class="caja-tabla">
          <table class="tabla tabla--financiera">
            <caption class="solo-lector">{{ tituloDeLosMovimientos() }}</caption>
            <thead>
              <tr>
                <th scope="col">Documento</th>
                <th scope="col">Fecha</th>
                <th scope="col" class="numero">Monto (USD)</th>
                <th scope="col">Concepto</th>
              </tr>
            </thead>
            <tbody>
              @for (movimiento of movimientos(); track movimiento.partidaId) {
                <tr>
                  <th scope="row" class="mono">{{ movimiento.documento ?? 'Sin documento' }}</th>
                  <td class="fecha">{{ movimiento.fecha | fecha }}</td>
                  <td class="numero"><conc-importe [valor]="movimiento.monto" [moneda]="false" /></td>
                  <td>{{ movimiento.concepto ?? '—' }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        @if (liquidacion.creditos; as creditos) {
          <dl class="franja suma">
            <div>
              <dt>Suma de los créditos</dt>
              <dd><conc-importe [valor]="creditos.suma" /></dd>
            </div>
            <div>
              <dt>Diferencia (suma − valor a pagar)</dt>
              <dd><conc-importe [valor]="creditos.diferencia" modo="diferencia" /></dd>
            </div>
          </dl>
        }
      }
    </section>
    }

    <section aria-labelledby="titulo-calculo">
      <h3 id="titulo-calculo" class="titulo-seccion">Cálculo del valor a pagar (USD)</h3>
      <conc-calculo-de-la-liquidacion
        [sumas]="liquidacion.sumas"
        [valorAPagar]="liquidacion.valorEsperado"
        [digitos]="liquidacion.numeroLiquidacion5d"
      />
    </section>

    <dl class="datos">
      <dt>Fechas de los vales</dt>
      <dd>{{ fechas() ?? '—' }}</dd>
      <dt>Fecha de pago</dt>
      <dd>
        @if (liquidacion.fechaPago && liquidacion.origenFechaPago) {
          {{ liquidacion.fechaPago | fecha }}, del
          {{ liquidacion.origenFechaPago === 'ESTADO_DE_CUENTA' ? 'estado de cuenta' : 'archivo del liquidador' }}
        } @else {
          —
        }
      </dd>
    </dl>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-5);
    }
    .franja {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-3) var(--conc-espacio-6);
      margin: 0;
    }
    .franja dt {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .franja dd {
      margin: 0;
      font-weight: var(--conc-peso-semi);
    }
    .tabla {
      margin: var(--conc-espacio-2) 0;
    }
    .datos {
      margin: 0;
    }
  `,
})
export class DetalleDeLaLiquidacion {
  readonly linea = input.required<LiquidacionContraEstadoDeCuenta>();
  /** Lo acreditado, como lo muestra la tabla: el único crédito o la suma del pago en varios, ambos del servidor. */
  readonly acreditado = input.required<string | null>();
  /** Mientras se elige el pago, sus créditos van en el paso, con su casilla, y aquí no se repiten. */
  readonly decidiendo = input(false);

  protected readonly fechas = computed(() => fechasDeLosVales(this.linea()));
  protected readonly movimientos = computed<readonly MovimientoDeEstadoDeCuenta[]>(() => {
    const { acreditacion, creditos } = this.linea();
    return creditos?.movimientos ?? (acreditacion ? [acreditacion] : []);
  });
  protected readonly tituloDeLosMovimientos = computed(() => {
    const { resultado, creditos } = this.linea();
    if (!creditos) {
      return 'Movimiento bancario';
    }
    if (resultado === 'COLISION') {
      return 'Créditos posibles';
    }
    return resultado === 'SIN_ACREDITACION' || resultado === 'PENDIENTE_LEGITIMO' ? 'Créditos descartados' : 'Créditos del pago';
  });
}
