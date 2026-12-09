import { Component, inject } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';

/** Lo que devuelve el diálogo: el documento con que el ERP contabilizó el archivo. */
export interface DocumentoDelErp {
  numeroDocumentoErp: string;
  fechaImportacion: string;
}

/** Registrar el documento del ERP de un archivo entregado: queda contabilizado, y sus vales también (EST-07). */
@Component({
  selector: 'conc-registrar-documento',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    MatDatepickerModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  template: `
    <h2 mat-dialog-title>Registrar el documento del ERP</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        <p>El archivo queda contabilizado y ya no se puede anular. Sus vouchers quedan contabilizados con este documento.</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Número de documento</mat-label>
          <input matInput formControlName="numero" maxlength="100" />
          @if (numero.touched && numero.invalid) {
            <mat-error>Escriba el número de documento.</mat-error>
          }
        </mat-form-field>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>Fecha de importación</mat-label>
          <input matInput [matDatepicker]="calendarioFecha" formControlName="fecha" placeholder="dd/mm/aaaa" />
          <mat-datepicker-toggle matIconSuffix [for]="calendarioFecha" />
          <mat-datepicker #calendarioFecha />
          @if (fecha.touched && fecha.invalid) {
            <mat-error>Elija la fecha de importación.</mat-error>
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
export class RegistrarDocumento {
  private readonly dialogo = inject<MatDialogRef<RegistrarDocumento, DocumentoDelErp>>(MatDialogRef);

  protected readonly numero = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(100)],
  });
  protected readonly fecha = new FormControl<Date | null>(null, { validators: [Validators.required] });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ numero: this.numero, fecha: this.fecha });

  protected confirmar(): void {
    const numero = this.numero.value.trim();
    if (this.formulario.invalid || numero === '') {
      this.formulario.markAllAsTouched();
      return;
    }
    this.dialogo.close({ numeroDocumentoErp: numero, fechaImportacion: aFechaDeLaApi(this.fecha.value) });
  }
}
