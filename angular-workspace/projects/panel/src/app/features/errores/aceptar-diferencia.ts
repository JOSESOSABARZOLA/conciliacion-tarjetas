import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { ErrorDeConciliacion, ImporteAlErp } from '../../core/api/contrato';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { Icono } from '../../shared/icono/icono';

/** Lo que decidió la analista al aceptar una diferencia de valor. */
export interface DiferenciaAceptada {
  importeAlErp: ImporteAlErp;
  justificacion: string;
}

/**
 * Aceptar la diferencia de valor de un vale con su cuenta por cobrar de AX (AP-367; AP-277): la analista elige qué
 * importe va al archivo del ERP y justifica la decisión, las dos cosas obligatorias.
 */
@Component({
  selector: 'conc-aceptar-diferencia',
  imports: [
    Dialogo,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatRadioModule,
    ImportePipe,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-dialogo #marco titulo="Aceptar la diferencia de valor">
        <dl class="cifras">
          <div>
            <dt>Vale {{ error.voucher ?? error.id }}</dt>
            <dd class="importe">{{ error.valorBanco | importe }}</dd>
          </div>
          <div>
            <dt>Cuenta por cobrar en el ERP</dt>
            <dd class="importe">{{ error.valorAx | importe }}</dd>
          </div>
          <div>
            <dt>Diferencia</dt>
            <dd class="importe"><strong>{{ error.diferencia | importe }}</strong></dd>
          </div>
        </dl>
        <p>
          El vale queda conciliado con esa cuenta por cobrar. La diferencia queda guardada, con quién la aceptó, cuándo y
          por qué.
        </p>
        <p id="importe-al-erp">¿Qué importe va al archivo del ERP?</p>
        <mat-radio-group formControlName="importeAlErp" aria-labelledby="importe-al-erp" class="opciones">
          <mat-radio-button value="VALE">El del vale, {{ error.valorBanco | importe }}: lo que pagó el banco</mat-radio-button>
          <mat-radio-button value="CXC"
            >El del ERP, {{ error.valorAx | importe }}: cierra exacta la cuenta por cobrar</mat-radio-button
          >
        </mat-radio-group>
        @if (importeAlErp.touched && importeAlErp.invalid) {
          <p class="error-de-campo" role="alert"><conc-icono nombre="exclamacion" />Elija qué importe va al ERP: es obligatorio.</p>
        }
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>Justificación (obligatorio)</mat-label>
          <textarea matInput formControlName="justificacion" rows="3" maxlength="500"></textarea>
          @if (justificacion.touched && justificacion.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba por qué se acepta la diferencia: es obligatorio.</mat-error>
          }
        </mat-form-field>
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit">Aceptar la diferencia</button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    .cifras > div {
      display: flex;
      justify-content: space-between;
      gap: var(--conc-espacio-4);
    }
    .opciones {
      display: flex;
      flex-direction: column;
      margin-bottom: var(--conc-espacio-4);
    }
    /* Con error, este va pegado a las opciones y el aire, debajo, antes del campo */
    .opciones:has(+ .error-de-campo) {
      margin-bottom: 0;
    }
    .opciones + .error-de-campo {
      margin-bottom: var(--conc-espacio-4);
    }
  `,
})
export class AceptarDiferencia {
  protected readonly error = inject<ErrorDeConciliacion>(MAT_DIALOG_DATA);
  private readonly dialogo = inject<MatDialogRef<AceptarDiferencia, DiferenciaAceptada>>(MatDialogRef);

  /** Sin valor de partida: la analista lo elige siempre (D1). */
  protected readonly importeAlErp = new FormControl<ImporteAlErp | null>(null, Validators.required);
  protected readonly justificacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({
    importeAlErp: this.importeAlErp,
    justificacion: this.justificacion,
  });

  protected confirmar(): void {
    const texto = this.justificacion.value.trim();
    const importe = this.importeAlErp.value;
    if (this.formulario.invalid || texto === '' || importe === null) {
      this.formulario.markAllAsTouched();
      return;
    }
    this.dialogo.close({ importeAlErp: importe, justificacion: texto });
  }
}
