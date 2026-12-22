import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ClipboardModule } from '@angular/cdk/clipboard';
import { MatButtonModule } from '@angular/material/button';
import { Icono } from '../icono/icono';

/** Un error explicado en lenguaje contable: qué pasó, por qué y qué hacer, con lo técnico aparte (CUI-11). */
export interface Diagnostico {
  quePaso: string;
  porQue: string | null;
  queHacer: string | null;
  /** Lo que pide soporte: código, estado HTTP, campos e identificador de la petición. Va plegado. */
  detalles: string[];
}

/** CUI-11: la tarjeta de diagnóstico. Con {@code reintentable}, ofrece «Volver a intentar» (AP-427). */
@Component({
  selector: 'conc-diagnostico',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, ClipboardModule, Icono],
  template: `
    <section class="diagnostico" role="alert">
      <h2 class="que-paso"><conc-icono nombre="exclamacion" /> {{ diagnostico().quePaso }}</h2>
      @if (diagnostico().porQue; as porQue) {
        <p><strong>Por qué:</strong> {{ porQue }}</p>
      }
      @if (diagnostico().queHacer; as queHacer) {
        <p><strong>Qué hacer:</strong> {{ queHacer }}</p>
      }
      @if (diagnostico().detalles.length > 0) {
        <details>
          <summary>Detalle para soporte</summary>
          <ul>
            @for (detalle of diagnostico().detalles; track $index) {
              <li class="huella">{{ detalle }}</li>
            }
          </ul>
          <button mat-button type="button" [cdkCopyToClipboard]="diagnostico().detalles.join('\n')">
            <conc-icono nombre="copiar" />
            Copiar el detalle
          </button>
        </details>
      }
      @if (reintentable()) {
        <button mat-stroked-button type="button" (click)="reintentar.emit()">Volver a intentar</button>
      }
    </section>
  `,
  styles: `
    .diagnostico {
      margin: var(--conc-espacio-4) 0;
      padding: var(--conc-espacio-4);
      border-left: var(--conc-acento-ancho) solid var(--conc-barra-peligro);
      border-radius: var(--conc-radio-pequeno);
      background: var(--conc-peligro-contenedor);
      color: var(--conc-peligro);
    }
    .que-paso {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      margin: 0 0 var(--conc-espacio-2);
      font: var(--conc-tipo-subtitulo);
    }
    p {
      margin: var(--conc-espacio-1) 0;
    }
  `,
})
export class TarjetaDeDiagnostico {
  readonly diagnostico = input.required<Diagnostico>();
  readonly reintentable = input(false);
  readonly reintentar = output<void>();
}
