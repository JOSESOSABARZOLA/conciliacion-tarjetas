import { ClipboardModule } from '@angular/cdk/clipboard';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Avisos } from '../../core/avisos/avisos';
import { Icono } from '../icono/icono';
import { MatTooltip } from '@angular/material/tooltip';

/**
 * Un valor largo que se lee abreviado y se copia entero (plan de la iteración 2, 1.14): una huella o un commit. Se ve
 * el principio, el valor completo queda para el lector de pantalla, y el botón lo copia con el `Clipboard`
 * del CDK, que ya viene con Material.
 */
@Component({
  selector: 'conc-copiable',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatTooltip, ClipboardModule, MatButtonModule, Icono],
  template: `
    <span class="valor">
      <span aria-hidden="true">{{ abreviado() }}</span>
      <span class="solo-lector">{{ valor() }}</span>
    </span>
    <button
      mat-icon-button
      type="button"
      class="copiar"
      [cdkCopyToClipboard]="valor()"
      (cdkCopyToClipboardCopied)="copiado($event)"
      [attr.aria-label]="'Copiar ' + nombre()"
      [matTooltip]="'Copiar ' + nombre()"
    >
      <conc-icono nombre="copiar" />
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      max-width: 100%;
    }
    .valor {
      font-family: var(--conc-mono);
      font-size: var(--conc-tamano-ayuda);
      font-variant-numeric: tabular-nums;
      white-space: nowrap; // Abreviado, cabe entero: no se parte letra a letra en una tabla estrecha
    }
    // Compacto, para no alargar la fila de una tabla o de una lista de datos; sigue por encima de los 24 px de WCAG 2.5.8
    .copiar {
      flex: none;
      --mat-icon-button-state-layer-size: 32px;
      width: 32px;
      height: 32px;
      padding: var(--conc-espacio-1);
      font-size: var(--conc-tamano-cuerpo);
    }
  `,
})
export class Copiable {
  readonly valor = input.required<string>();
  /** Qué se copia, para el botón: «la huella completa», «el commit completo». */
  readonly nombre = input.required<string>();
  /** Cuántos caracteres se ven; el resto se cambia por «…». */
  readonly largo = input(12);

  private readonly avisos = inject(Avisos);

  protected readonly abreviado = computed(() => {
    const valor = this.valor();
    return valor.length > this.largo() ? `${valor.slice(0, this.largo())}…` : valor;
  });

  protected copiado(bien: boolean): void {
    if (bien) {
      this.avisos.exito('Copiado al portapapeles');
    }
  }
}
