import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';

/**
 * Ninguno de los créditos posibles es el pago de la liquidación (OPA-085; AP-296): quedan descartados para ella con el
 * motivo, y sus vales siguen esperando al banco. Devuelve el motivo.
 */
@Component({
  selector: 'conc-ninguno-es-el-pago',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule],
  template: `
    <h2 mat-dialog-title>Ninguno es el pago</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>
          Los {{ linea.creditos?.movimientos?.length ?? 0 }} créditos posibles quedan descartados para la liquidación
          {{ linea.numeroLiquidacion ?? linea.liquidacionId }}, que queda sin acreditación: sus vales siguen esperando al
          banco. Queda quién y por qué.
        </p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Motivo</mat-label>
          <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
          @if (motivo.touched && motivo.invalid) {
            <mat-error>Escriba por qué ninguno es el pago.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Ninguno es el pago</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class NingunoEsElPago {
  private readonly dialogo = inject<MatDialogRef<NingunoEsElPago, string>>(MatDialogRef);
  protected readonly linea = inject<LiquidacionContraEstadoDeCuenta>(MAT_DIALOG_DATA);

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
