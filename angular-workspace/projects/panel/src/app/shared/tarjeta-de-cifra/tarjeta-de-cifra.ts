import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Params, RouterLink } from '@angular/router';
import { Icono, NombreDeIcono } from '../icono/icono';

/** Si la cifra pide una acción, y con qué urgencia. */
export type PideAccion = 'no' | 'advertencia' | 'peligro';

/** Un enlace de la tarjeta: a dónde lleva y con qué parámetros. */
export interface EnlaceDeTarjeta {
  texto: string;
  ruta: string | readonly (string | number)[];
  parametros?: Params;
}

/**
 * Una cifra destacada (rediseño, plan §6). La cifra es **el texto del backend**, ya formateado por la pantalla con sus
 * tuberías: la tarjeta no calcula nada. La variante que pide acción lleva un borde superior de color y, además, un
 * icono con el motivo en texto: el color nunca es la única señal (RNF-070).
 */
@Component({
  selector: 'conc-tarjeta-de-cifra',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, Icono],
  template: `
    <article class="cifra" [class]="'cifra cifra--' + pideAccion()">
      <div class="cabecera">
        <p class="etiqueta">{{ etiqueta() }}</p>
        @if (pideAccion() !== 'no' && motivo()) {
          <span class="motivo">
            <conc-icono [nombre]="iconoDelMotivo()" />
            <span>{{ motivo() }}</span>
          </span>
        }
      </div>
      <!-- En una línea: la cifra sin espacios alrededor, tal como llega -->
      <p class="valor">{{ cifra() }}@if (resuelta()) {<conc-icono nombre="verificacion" class="resuelta" />}</p>
      @if (detalle()) {
        <p class="detalle">{{ detalle() }}</p>
      }
      @if (enlace(); as e) {
        <a class="enlace" [routerLink]="e.ruta" [queryParams]="e.parametros">{{ e.texto }}</a>
      }
    </article>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .cifra {
      height: 100%;
      box-sizing: border-box;
      padding: var(--conc-espacio-4) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
    }
    .cifra--advertencia {
      border-top: 3px solid var(--conc-barra-advertencia);
    }
    .cifra--peligro {
      border-top: 3px solid var(--conc-barra-peligro);
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2);
    }
    .etiqueta {
      margin: 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      font-weight: 500;
      color: var(--conc-texto-secundario);
    }
    .motivo {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      min-height: 24px;
      padding: 0 var(--conc-espacio-2) 0 var(--conc-espacio-1);
      border-radius: var(--conc-radio-pildora);
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
      font-weight: 600;
    }
    .cifra--advertencia .motivo {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .cifra--peligro .motivo {
      color: var(--conc-peligro);
      background: var(--conc-peligro-contenedor);
    }
    .valor {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      margin: var(--conc-espacio-1) 0 0;
      font-size: var(--conc-tamano-titulo);
      line-height: var(--conc-interlinea-titulo);
      font-weight: 700;
      letter-spacing: -0.01em;
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    .resuelta {
      font-size: var(--conc-tamano-seccion);
      color: var(--conc-exito);
    }
    .detalle {
      margin: var(--conc-espacio-1) 0 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
      font-variant-numeric: tabular-nums;
    }
    .enlace {
      display: inline-block;
      margin-top: var(--conc-espacio-2);
      font-weight: 600;
    }
  `,
})
export class TarjetaDeCifra {
  readonly etiqueta = input.required<string>();
  /** La cifra tal como la manda el backend, ya formateada. */
  readonly cifra = input.required<string>();
  readonly detalle = input<string | null>(null);
  readonly enlace = input<EnlaceDeTarjeta | null>(null);
  readonly pideAccion = input<PideAccion>('no');
  /** El motivo en texto: obligatorio en la práctica cuando la tarjeta pide acción. */
  readonly motivo = input<string | null>(null);
  /** Nada pendiente: un icono de éxito junto a la cifra; el detalle lo dice en texto (plan de la iteración 2, 1.13). */
  readonly resuelta = input(false);

  protected readonly iconoDelMotivo = computed<NombreDeIcono>(() =>
    this.pideAccion() === 'peligro' ? 'exclamacion' : 'alerta',
  );
}
