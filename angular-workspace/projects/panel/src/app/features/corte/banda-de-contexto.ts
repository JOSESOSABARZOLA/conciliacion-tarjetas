import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { CorteDetalle } from '../../core/api/contrato';
import { CorteConocido } from '../../core/marco/cortes-conocidos';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { nombreDelCorte } from '../../shared/formato/formatos';
import { ETAPAS_DEL_CORTE, pasoActual } from './etapas-del-corte';

/**
 * UXC-37: el liquidador, el periodo, la etapa y el estado del corte en una sola línea, encima de sus pestañas (UXI-14).
 * Con ella, el título de cada pestaña es corto y no los repite (UXM-05; F25). No es un título: el `h1` es el de la
 * pestaña.
 */
@Component({
  selector: 'conc-banda-de-contexto',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [EtiquetaDeEstado],
  template: `
    <div class="contexto-del-corte" role="group" aria-label="Corte">
      @if (conocido(); as corte) {
        <strong>{{ corte.liquidador }}</strong>
        <span>{{ periodo() }}</span>
      } @else {
        <strong>Corte {{ corteId() }}</strong>
      }
      @if (corte(); as actual) {
        @if (etapa(); as paso) {
          <span class="etapa">Etapa {{ paso.numero }} de {{ totalDeEtapas }}: {{ paso.titulo }}</span>
        }
        <conc-estado dominio="corte" [codigo]="actual.estado" />
      }
    </div>
  `,
  styles: `
    @use 'puntos-de-corte' as pc;

    .contexto-del-corte {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-1) var(--conc-espacio-4);
      margin: 0 0 var(--conc-espacio-2);
      padding: var(--conc-espacio-2) var(--conc-espacio-4);
      border: var(--conc-borde-ancho) solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
      background: var(--conc-superficie);
      font: var(--conc-tipo-cuerpo);
      color: var(--conc-texto-secundario);
    }
    strong {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-texto);
    }
    .etapa {
      color: var(--conc-texto);
    }
    @include pc.desde(pc.$medio) {
      .etapa {
        padding-left: var(--conc-espacio-4);
        border-left: var(--conc-borde-ancho) solid var(--conc-borde);
      }
    }
  `,
})
export class BandaDeContexto {
  readonly corteId = input.required<string>();
  /** Su liquidador y las fechas de sus vales, cuando llegan. */
  readonly conocido = input<CorteConocido>();
  /** El corte del servidor, con su estado y su etapa. */
  readonly corte = input<CorteDetalle | null>(null);

  protected readonly totalDeEtapas = ETAPAS_DEL_CORTE.length;
  /** Las fechas de sus vales, no la semana calculada (AP-442); sin preparar, «Corte por preparar» (AP-444). */
  protected readonly periodo = computed(() => {
    const corte = this.conocido();
    return corte ? nombreDelCorte(corte) : '';
  });
  protected readonly etapa = computed(() => {
    const corte = this.corte();
    return corte ? pasoActual(corte) : null;
  });
}
