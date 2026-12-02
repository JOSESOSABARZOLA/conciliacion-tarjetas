import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';

/** Lo que se confirma: título con la acción, la consecuencia y, si hace falta, el motivo (CUI-29). */
export interface DatosDeConfirmacion {
  titulo: string;
  consecuencia: string;
  accion: string;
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
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule],
  template: `
    <h2 mat-dialog-title>{{ datos.titulo }}</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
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
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit" [class.destructiva]="datos.destructiva">{{ datos.accion }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    .destructiva {
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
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
  const respuesta: unknown = await firstValueFrom(
    dialogo.open<Confirmacion, DatosDeConfirmacion, Confirmada>(Confirmacion, { data: datos, width: '32rem' }).afterClosed(),
  );
  return typeof respuesta === 'object' && respuesta !== null ? (respuesta as Confirmada) : null;
}
