import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

/** Rechazar un cruce con el estado de cuenta, con su motivo. Devuelve el motivo. */
@Component({
  selector: 'conc-rechazar-cruce',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Rechazar el cruce</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>La acreditación no se asigna a esta liquidación y el par no se vuelve a proponer. Queda quién y por qué.</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Motivo</mat-label>
          <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
          @if (motivo.touched && motivo.invalid) {
            <mat-error>Escriba por qué se rechaza.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Rechazar</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class RechazarCruce {
  private readonly dialogo = inject<MatDialogRef<RechazarCruce, string>>(MatDialogRef);

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo });

  protected confirmar(): void {
    const texto = this.motivo.value.trim();
    if (this.motivo.invalid || texto === '') {
      this.motivo.markAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
