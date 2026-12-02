import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

/** DLG-03: descartar uno o varios errores con su justificación, obligatoria (VF-27). Devuelve la justificación. */
@Component({
  selector: 'conc-descartar-errores',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Descartar {{ cantidad }} {{ cantidad === 1 ? 'error' : 'errores' }}</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>
          Descarte solo lo que no es un error. El vale sigue fuera de lo conciliado y no va al archivo del ERP; el error
          deja de impedir el cierre del corte. Queda quién lo descartó, cuándo y por qué.
        </p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Justificación</mat-label>
          <textarea matInput formControlName="justificacion" rows="3" maxlength="500"></textarea>
          @if (justificacion.touched && justificacion.invalid) {
            <mat-error>Escriba por qué se descarta.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Descartar</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class DescartarErrores {
  protected readonly cantidad = inject<number>(MAT_DIALOG_DATA);
  private readonly dialogo = inject<MatDialogRef<DescartarErrores, string>>(MatDialogRef);

  protected readonly justificacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ justificacion: this.justificacion });

  protected confirmar(): void {
    const texto = this.justificacion.value.trim();
    if (this.justificacion.invalid || texto === '') {
      this.justificacion.markAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
