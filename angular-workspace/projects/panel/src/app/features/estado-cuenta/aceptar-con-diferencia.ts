import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';

/**
 * Aceptar una acreditación con otro monto (AP-277): tolerancia cero, así que la decide una persona y deja por qué.
 * Devuelve la justificación.
 */
@Component({
  selector: 'conc-aceptar-con-diferencia',
  imports: [
    ImportePipe,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Aceptar con diferencia</h2>
    <form [formGroup]="formulario" (ngSubmit)="aceptar()">
      <mat-dialog-content>
        <dl class="datos">
          <dt>Liquidación</dt>
          <dd>{{ linea.numeroLiquidacion ?? linea.liquidacionId }}</dd>
          <dt>Valor a pagar</dt>
          <dd class="importe">{{ linea.valorEsperado | importe }}</dd>
          <dt>Monto acreditado</dt>
          <dd class="importe">{{ linea.acreditacion?.monto | importe }}</dd>
          <dt>Diferencia</dt>
          <dd class="importe">{{ linea.diferencia | importe }}</dd>
        </dl>
        <p>
          La liquidación queda conciliada con el banco con esta diferencia. No se registra ningún asiento contable, y la
          diferencia sigue en el reporte para el banco.
        </p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Justificación</mat-label>
          <textarea matInput formControlName="justificacion" rows="3" maxlength="500"></textarea>
          @if (justificacion.touched && justificacion.invalid) {
            <mat-error>Escriba por qué acepta la diferencia.</mat-error>
          }
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancelar</button>
        <button mat-flat-button type="submit">Aceptar con diferencia</button>
      </mat-dialog-actions>
    </form>
  `,
})
export class AceptarConDiferencia {
  private readonly dialogo = inject<MatDialogRef<AceptarConDiferencia, string>>(MatDialogRef);
  protected readonly linea = inject<LiquidacionContraEstadoDeCuenta>(MAT_DIALOG_DATA);

  protected readonly justificacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ justificacion: this.justificacion });

  protected aceptar(): void {
    const texto = this.justificacion.value.trim();
    if (this.justificacion.invalid || texto === '') {
      this.justificacion.markAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
