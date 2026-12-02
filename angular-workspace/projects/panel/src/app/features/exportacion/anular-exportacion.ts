import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

/**
 * Anular un archivo al ERP que no se contabilizó: sus vouchers vuelven a estar por exportar (AP-228). Exige confirmar
 * que el ERP no lo importó. Devuelve el motivo.
 */
@Component({
  selector: 'conc-anular-exportacion',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Anular el archivo</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>Sus vouchers vuelven a conciliados y se pueden exportar en un archivo nuevo. Queda quién y por qué.</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Motivo</mat-label>
          <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
          @if (motivo.touched && motivo.invalid) {
            <mat-error>Escriba por qué se anula.</mat-error>
          }
        </mat-form-field>
        <mat-checkbox formControlName="confirma">Confirmo que el ERP no importó este archivo</mat-checkbox>
        @if (confirma.touched && confirma.invalid) {
          <p class="error" role="alert">Confirme que el ERP no lo importó para poder anularlo.</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Anular</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class AnularExportacion {
  private readonly dialogo = inject<MatDialogRef<AnularExportacion, string>>(MatDialogRef);

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  protected readonly confirma = new FormControl(false, { nonNullable: true, validators: [Validators.requiredTrue] });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo, confirma: this.confirma });

  protected confirmar(): void {
    const texto = this.motivo.value.trim();
    if (this.formulario.invalid || texto === '') {
      this.formulario.markAllAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
