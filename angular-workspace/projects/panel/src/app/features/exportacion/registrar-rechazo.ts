import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

/** Registrar que el ERP rechazó un archivo entregado, con lo que dijo. Devuelve el detalle. */
@Component({
  selector: 'conc-registrar-rechazo',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Registrar el rechazo del ERP</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>El archivo queda rechazado. Para volver a exportar sus vouchers, anúlelo después.</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Qué dijo el ERP</mat-label>
          <textarea matInput formControlName="detalle" rows="3" maxlength="1000"></textarea>
          @if (detalle.touched && detalle.invalid) {
            <mat-error>Escriba el motivo del rechazo.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Registrar</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class RegistrarRechazo {
  private readonly dialogo = inject<MatDialogRef<RegistrarRechazo, string>>(MatDialogRef);

  protected readonly detalle = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(1000)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ detalle: this.detalle });

  protected confirmar(): void {
    const texto = this.detalle.value.trim();
    if (this.detalle.invalid || texto === '') {
      this.detalle.markAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
