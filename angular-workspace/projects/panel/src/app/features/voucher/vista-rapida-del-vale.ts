import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DetalleDeVoucher } from '../../core/api/contrato';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Icono } from '../../shared/icono/icono';
import { Importe } from '../../shared/importe/importe';
import { comparacionDelVale, estadoDelCruce } from './cruce-del-vale';

/**
 * UXM-23: la vista rápida del vale, junto a su lista: sus datos, con qué cuenta por cobrar cruzó y qué no coincide. Los
 * datos tal como llegaron, los cálculos y la historia siguen en su página (SCR-007), con su enlace propio.
 */
@Component({
  selector: 'conc-vista-rapida-del-vale',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [EtiquetaDeEstado, FechaPipe, Icono, Importe],
  template: `
    @let d = detalle();
    <dl class="datos">
      <dt>Estado</dt>
      <dd><conc-estado dominio="voucher" [codigo]="d.vale.estado" /></dd>
      <dt>Valor</dt>
      <dd class="valor"><conc-importe [valor]="d.vale.valor" /></dd>
      <dt>Lote</dt>
      <dd class="mono">{{ d.vale.lote ?? '—' }}</dd>
      <dt>Autorización</dt>
      <dd class="mono">{{ d.vale.autorizacion ?? '—' }}</dd>
      <dt>Liquidación</dt>
      <dd class="mono">{{ d.vale.liquidacion ?? '—' }}</dd>
      <dt>Marca</dt>
      <dd>{{ d.vale.marca ?? '—' }}</dd>
      <dt>Fecha del vale</dt>
      <dd>{{ d.vale.fecha | fecha }}</dd>
      @if (d.error; as error) {
        <dt>Error</dt>
        <dd>{{ error.etiqueta }}</dd>
      }
      <dt>Documento del ERP</dt>
      <dd>{{ d.documentoDelErp ?? 'Sin contabilizar' }}</dd>
    </dl>

    <h3 class="titulo-seccion">Cuenta por cobrar</h3>
    @if (d.cruce; as cruce) {
      <p class="cuenta">
        <span class="mono">{{ cruce.cuentaPorCobrar.asiento }}</span>
        <conc-estado dominio="cruce" [codigo]="estadoDelCruce(cruce)" />
      </p>
      @for (distinto of queDifiere(); track distinto.dato) {
        <p class="distinto">
          <conc-icono nombre="alerta" />
          <span>
            <strong>{{ distinto.dato }}:</strong> {{ distinto.a ?? '—' }} en el vale · {{ distinto.b ?? '—' }} en el ERP, no coincide
          </span>
        </p>
      } @empty {
        <p class="texto-secundario">Coincide en todos los datos que se comparan.</p>
      }
    } @else {
      <p class="texto-secundario">Sin cruce con una cuenta por cobrar.</p>
    }
  `,
  styles: `
    .datos {
      margin: 0 0 var(--conc-espacio-5);
    }
    .valor {
      font-weight: var(--conc-peso-semi);
    }
    p {
      margin: var(--conc-espacio-2) 0 0;
    }
    .cuenta {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .distinto {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-2);
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    .distinto conc-icono {
      flex: none;
      color: var(--conc-advertencia);
    }
  `,
})
export class VistaRapidaDelVale {
  readonly detalle = input.required<DetalleDeVoucher>();

  protected readonly estadoDelCruce = estadoDelCruce;
  protected readonly queDifiere = computed(() => comparacionDelVale(this.detalle()).filter((fila) => fila.coincide === false));
}
