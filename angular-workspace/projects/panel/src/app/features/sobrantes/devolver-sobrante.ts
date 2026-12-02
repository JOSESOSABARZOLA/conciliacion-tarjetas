import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

/** DLG-09: devolver un sobrante a errores, con su motivo. Devuelve el motivo. */
@Component({
  selector: 'conc-devolver-sobrante',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Devolver el sobrante a errores</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>El sobrante se anula y su vale vuelve a la bandeja de errores con un error nuevo. Queda quién y por qué.</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Motivo</mat-label>
          <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
          @if (motivo.touched && motivo.invalid) {
            <mat-error>Escriba por qué se devuelve.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Devolver</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class DevolverSobrante {
  private readonly dialogo = inject<MatDialogRef<DevolverSobrante, string>>(MatDialogRef);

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
