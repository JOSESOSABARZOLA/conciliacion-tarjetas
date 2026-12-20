import { Component, inject } from '@angular/core';
import { Dialogo } from '../dialogo/dialogo';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { abrirDialogo } from '../dialogo/abrir-dialogo';

/** Un dato de lo que se confirma, ya formateado: la etiqueta y su valor. */
export interface DatoDelResumen {
  etiqueta: string;
  valor: string;
}

/** Lo que se confirma: título con la acción, la consecuencia, el resumen si hace falta y el motivo (CUI-29). */
export interface DatosDeConfirmacion {
  titulo: string;
  consecuencia: string;
  accion: string;
  /** Sobre qué se actúa, para no confirmar a ciegas (DLG-07: el resumen de la propuesta). */
  resumen?: DatoDelResumen[];
  destructiva?: boolean;
  /** Si se pide el motivo, con qué etiqueta; se queda guardado en la auditoría de la acción. */
  motivo?: string;
}

/** La respuesta: confirmada, con el motivo si se pidió. Cancelar devuelve nulo. */
export interface Confirmada {
  motivo: string | null;
}

/** CUI-29: confirmar una acción importante o irreversible. Material atrapa el foco y lo devuelve al cerrar. */
@Component({
  selector: 'conc-confirmacion',
  imports: [Dialogo, ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-dialogo #marco [titulo]="datos.titulo">
        @if (datos.resumen?.length) {
          <dl class="resumen">
            @for (dato of datos.resumen; track dato.etiqueta) {
              <dt>{{ dato.etiqueta }}</dt>
              <dd>{{ dato.valor }}</dd>
            }
          </dl>
        }
        <p>{{ datos.consecuencia }}</p>
        @if (datos.motivo) {
          <mat-form-field appearance="outline" class="campo">
            <mat-label>{{ datos.motivo }} (obligatorio)</mat-label>
            <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
            @if (motivo.touched && motivo.invalid) {
              <mat-error>Escriba el motivo.</mat-error>
            }
          </mat-form-field>
        }
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit" [class.boton-peligro]="datos.destructiva">{{ datos.accion }}</button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    .resumen {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-4);
      margin: 0 0 var(--conc-espacio-4);
    }
    .resumen dt {
      font-weight: 600;
    }
    .resumen dd {
      margin: 0;
    }
  `,
})
export class Confirmacion {
  private readonly dialogo = inject<MatDialogRef<Confirmacion, Confirmada>>(MatDialogRef);
  protected readonly datos = inject<DatosDeConfirmacion>(MAT_DIALOG_DATA);

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: this.datos.motivo ? [Validators.required, Validators.maxLength(500)] : [],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo });

  protected confirmar(): void {
    const texto = this.motivo.value.trim();
    if (this.datos.motivo && (this.motivo.invalid || texto === '')) {
      this.motivo.markAsTouched();
      return;
    }
    this.dialogo.close({ motivo: this.datos.motivo ? texto : null });
  }
}

/**
 * Abre la confirmación y espera la respuesta: nulo si se cancela, con Escape, fuera del diálogo o con «Cancelar», que
 * cierra con un texto vacío.
 */
export async function confirmar(dialogo: MatDialog, datos: DatosDeConfirmacion): Promise<Confirmada | null> {
  const respuesta: unknown = await abrirDialogo<Confirmacion, DatosDeConfirmacion, Confirmada>(dialogo, Confirmacion, 'pequeno', datos);
  return typeof respuesta === 'object' && respuesta !== null ? (respuesta as Confirmada) : null;
}
