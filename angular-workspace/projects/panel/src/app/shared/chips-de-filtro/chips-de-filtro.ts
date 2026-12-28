import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/** Una opción del filtro. El conteo, solo si lo da el servidor: el panel no cuenta (plan del rediseño §4, C6). */
export interface OpcionDeFiltro {
  valor: string;
  texto: string;
  conteo?: number | null;
}

/**
 * Chips de filtro de una sola elección (rediseño, plan §6), con `aria-pressed` en cada uno. No escribe la dirección:
 * la pantalla recibe `cambio` y guarda el filtro con su propia lógica, como hace el corte con su lista.
 */
@Component({
  selector: 'conc-chips-de-filtro',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="chips" [class.pestanas]="variante() === 'pestanas'" role="group" [attr.aria-label]="etiqueta()">
      @for (opcion of opciones(); track opcion.valor) {
        <button
          type="button"
          class="chip"
          [class.chip--sin-casos]="opcion.conteo === 0"
          [attr.aria-pressed]="opcion.valor === elegido()"
          (click)="elegir(opcion.valor)"
        >
          <span>{{ opcion.texto }}</span>
          @if (opcion.conteo !== null && opcion.conteo !== undefined) {
            <span class="conteo">{{ opcion.conteo }}</span>
          }
        </button>
      }
    </div>
  `,
  styles: `
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      min-height: 40px;
      padding: 0 var(--conc-espacio-3);
      border-radius: var(--conc-radio-pildora);
      border: 1px solid var(--conc-borde-control);
      background: var(--conc-superficie);
      color: var(--conc-texto);
      font: inherit;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      font-weight: var(--conc-peso-dato);
      cursor: pointer;
    }
    .chip:hover {
      background: var(--conc-fondo);
    }
    /* Sin casos, según el conteo del servidor: borde discontinuo y al final (plan de la iteración 2, 1.10). */
    .chip--sin-casos {
      border-style: dashed;
      color: var(--conc-texto-secundario);
    }
    .chip[aria-pressed='true'] {
      background: var(--conc-marca-suave);
      border-color: var(--conc-marca);
      color: var(--conc-marca-intenso);
      font-weight: var(--conc-peso-semi);
    }
    .conteo {
      font-weight: var(--conc-peso-semi);
      font-variant-numeric: tabular-nums;
      color: var(--conc-texto-secundario);
    }
    .chip[aria-pressed='true'] .conteo {
      color: var(--conc-marca-intenso);
    }
    /* Como pestañas subrayadas (prototipo, AP-313): el mismo filtro de una sola elección, con otra forma. */
    .pestanas {
      gap: var(--conc-espacio-1);
      border-bottom: 1px solid var(--conc-borde);
    }
    .pestanas .chip {
      margin-bottom: -1px;
      padding: 0 var(--conc-espacio-3);
      border: 0;
      border-bottom: 2px solid transparent;
      border-radius: 0;
      background: transparent;
      color: var(--conc-texto-secundario);
      font-size: var(--conc-tamano-cuerpo);
    }
    .pestanas .chip:hover {
      background: transparent;
      color: var(--conc-texto);
    }
    .pestanas .chip[aria-pressed='true'] {
      background: transparent;
      border-bottom-color: var(--conc-marca);
      color: var(--conc-marca-intenso);
    }
    .pestanas .conteo {
      min-width: 20px;
      padding: 0 var(--conc-espacio-1);
      border-radius: var(--conc-radio-pildora);
      background: var(--conc-neutro-contenedor);
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-cuerpo);
      text-align: center;
    }
  `,
})
export class ChipsDeFiltro {
  /** Lo que filtra, para el lector de pantalla: «Filtrar por estado». */
  readonly etiqueta = input.required<string>();
  readonly opciones = input.required<readonly OpcionDeFiltro[]>();
  readonly elegido = input<string>('');
  /** `pestanas`: la misma elección con forma de pestañas subrayadas, para cambiar de vista en una pantalla. */
  readonly variante = input<'chips' | 'pestanas'>('chips');
  readonly cambio = output<string>();

  protected elegir(valor: string): void {
    if (valor !== this.elegido()) {
      this.cambio.emit(valor);
    }
  }
}

/**
 * Las opciones con casos primero y las que el servidor cuenta en 0 al final, cada grupo en su orden. Solo reordena: el
 * conteo es el del servidor (plan de la iteración 2, 1.10).
 */
export function conLasVaciasAlFinal(opciones: readonly OpcionDeFiltro[]): OpcionDeFiltro[] {
  return [...opciones.filter((opcion) => opcion.conteo !== 0), ...opciones.filter((opcion) => opcion.conteo === 0)];
}
