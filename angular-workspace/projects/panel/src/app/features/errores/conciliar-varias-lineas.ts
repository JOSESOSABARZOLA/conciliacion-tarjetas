import { Component, inject } from '@angular/core';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ErrorDeConciliacion } from '../../core/api/contrato';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { Icono } from '../../shared/icono/icono';

/**
 * Conciliar el vale de una partida en varias líneas con todas sus líneas de AX, con la justificación obligatoria
 * (AP-364; EXC-03). Lo decide la analista después de revisar el rastro. Devuelve la justificación.
 */
@Component({
  selector: 'conc-conciliar-varias-lineas',
  imports: [
    Dialogo,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    ImportePipe,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-dialogo #marco titulo="Conciliar con sus líneas del ERP">
        <p>
          El vale {{ error.voucher ?? error.id }} de
          {{ error.valorBanco | importe }} se concilia con todas las cuentas por
          cobrar del ERP con sus mismas llaves, que juntas suman
          {{ error.valorAx | importe }}. Hágalo solo si son el mismo cobro
          registrado en varias líneas: revise antes su rastro.
        </p>
        <p>
          El vale queda conciliado y va al archivo del ERP con una línea por
          cada cuenta por cobrar. Queda quién lo decidió, cuándo y por qué.
        </p>
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>Justificación (obligatorio)</mat-label>
          <textarea
            matInput
            formControlName="justificacion"
            rows="3"
            maxlength="500"
          ></textarea>
          @if (justificacion.touched && justificacion.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba por qué son el mismo cobro: es obligatorio.</mat-error>
          }
        </mat-form-field>
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit">Conciliar</button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
})
export class ConciliarVariasLineas {
  protected readonly error = inject<ErrorDeConciliacion>(MAT_DIALOG_DATA);
  private readonly dialogo =
    inject<MatDialogRef<ConciliarVariasLineas, string>>(MatDialogRef);

  protected readonly justificacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({
    justificacion: this.justificacion,
  });

  protected confirmar(): void {
    const texto = this.justificacion.value.trim();
    if (this.justificacion.invalid || texto === '') {
      this.justificacion.markAsTouched();
      return;
    }
    this.dialogo.close(texto);
  }
}
