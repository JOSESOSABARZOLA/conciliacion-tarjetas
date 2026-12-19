import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Diagnostico, TarjetaDeDiagnostico } from '../diagnostico/diagnostico';
import { Icono } from '../icono/icono';

/** Una descarga de la pantalla: qué es y en qué formato. */
export interface Descarga {
  clave: string;
  texto: string;
  /** «Excel», «texto». */
  formato: string;
}

/**
 * UXC-31: las descargas de una pantalla como botones de texto que dicen qué descargan y en qué formato (UX-03 01 §3).
 * No llama a la API: avisa de la descarga pedida y la pantalla usa `DescargaArchivoService`. Mientras se prepara, el
 * botón dice «Preparando…» y conserva el foco; si falla, el error se explica en tres partes (UXA-21).
 */
@Component({
  selector: 'conc-barra-de-descargas',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, Icono, TarjetaDeDiagnostico],
  template: `
    <div class="barra-de-descargas" role="group" [attr.aria-label]="etiqueta()">
      @for (descarga of descargas(); track descarga.clave) {
        <button
          mat-button
          type="button"
          [disabled]="preparando() === descarga.clave"
          [disabledInteractive]="true"
          (click)="preparando() === descarga.clave || descargar.emit(descarga.clave)"
        >
          <conc-icono nombre="descargar" />
          {{ preparando() === descarga.clave ? 'Preparando…' : descarga.texto + ' (' + descarga.formato + ')' }}
        </button>
      }
    </div>
    @if (error(); as diagnostico) {
      <conc-diagnostico [diagnostico]="diagnostico" />
    }
  `,
  styles: `
    .barra-de-descargas {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
    }
  `,
})
export class BarraDeDescargas {
  readonly etiqueta = input('Descargas');
  readonly descargas = input.required<readonly Descarga[]>();
  /** La clave de la descarga que se está preparando. */
  readonly preparando = input<string | null>(null);
  readonly error = input<Diagnostico | null>(null);
  readonly descargar = output<string>();
}
