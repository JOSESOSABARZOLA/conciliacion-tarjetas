import { Component, inject, signal } from '@angular/core';
import { Diagnostico } from '../diagnostico/diagnostico';
import { Dialogo } from '../dialogo/dialogo';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { abrirDialogo } from '../dialogo/abrir-dialogo';

/** Un dato de lo que se confirma, ya formateado: la etiqueta y su valor. */
export interface DatoDelResumen {
  etiqueta: string;
  valor: string;
}

/**
 * Lo que se confirma: título con la acción, la consecuencia y el resumen si hace falta (CUI-29). Sin motivo: una acción
 * que lo pide va por `justificar()`, con su ayuda, su «Guardando…» y su error (F23, AP-476).
 */
export interface DatosDeConfirmacion {
  titulo: string;
  consecuencia: string;
  accion: string;
  /** Sobre qué se actúa, para no confirmar a ciegas (DLG-07: el resumen de la propuesta). */
  resumen?: DatoDelResumen[];
  destructiva?: boolean;
  /** Un segundo párrafo, si la consecuencia no basta. */
  nota?: string;
  /**
   * La acción, que pone la pantalla (N12): la ventana espera con el botón en curso y, si falla, muestra el diagnóstico
   * con el que rechaza (`conDiagnostico()`) y sigue abierta. Sin ella, solo devuelve la respuesta.
   */
  guardar?: () => Promise<void>;
  /** El texto del botón mientras tanto; por omisión, «Guardando…». */
  enCurso?: string;
}

/** CUI-29: confirmar una acción importante o irreversible. Material atrapa el foco y lo devuelve al cerrar. */
@Component({
  selector: 'conc-confirmacion',
  imports: [Dialogo, MatButtonModule],
  template: `
    <conc-dialogo #marco [titulo]="datos.titulo" [ocupado]="guardando()" [error]="error()">
      @if (datos.resumen?.length) {
        <dl class="resumen">
          @for (dato of datos.resumen; track dato.etiqueta) {
            <dt>{{ dato.etiqueta }}</dt>
            <dd>{{ dato.valor }}</dd>
          }
        </dl>
      }
      <p>{{ datos.consecuencia }}</p>
      @if (datos.nota) {
        <p>{{ datos.nota }}</p>
      }
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" [disabled]="guardando()" (click)="marco.pedirCierre()">Cancelar</button>
        <button
          mat-flat-button
          type="button"
          [class.boton-peligro]="datos.destructiva"
          [disabled]="guardando()"
          [disabledInteractive]="true"
          (click)="confirmar()"
        >
          {{ guardando() ? (datos.enCurso ?? 'Guardando…') : datos.accion }}
        </button>
      </ng-container>
    </conc-dialogo>
  `,
  styles: `
    .resumen {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-4);
      margin: 0 0 var(--conc-espacio-4);
    }
    .resumen dt {
      font-weight: var(--conc-peso-semi);
    }
    .resumen dd {
      margin: 0;
    }
  `,
})
export class Confirmacion {
  private readonly dialogo = inject<MatDialogRef<Confirmacion, true>>(MatDialogRef);
  protected readonly datos = inject<DatosDeConfirmacion>(MAT_DIALOG_DATA);

  protected readonly guardando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  protected async confirmar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    if (this.datos.guardar) {
      this.guardando.set(true);
      this.error.set(null);
      try {
        await this.datos.guardar();
      } catch (error) {
        this.error.set(error as Diagnostico);
        this.guardando.set(false);
        return;
      }
    }
    this.dialogo.close(true);
  }
}

/** Abre la confirmación y espera la respuesta: si se confirmó y, con `guardar`, si se hizo. Escape, el velo, cerrar o «Cancelar» la dejan en falso. */
export async function confirmar(dialogo: MatDialog, datos: DatosDeConfirmacion): Promise<boolean> {
  return (await abrirDialogo<Confirmacion, DatosDeConfirmacion, true>(dialogo, Confirmacion, 'pequeno', datos)) === true;
}
