import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { Alerta } from '../../shared/alerta/alerta';
import { Icono } from '../../shared/icono/icono';

/** Lo que devuelve el diálogo: el documento con que el ERP contabilizó el archivo. */
export interface DocumentoDelErp {
  numeroDocumentoErp: string;
  fechaImportacion: string;
}

/** Lo que recibe la ventana: el nombre del archivo y la llamada, que rechaza con su diagnóstico si falla (N12). */
export interface DatosDelRegistro {
  archivo: string;
  guardar: (documento: DocumentoDelErp) => Promise<void>;
}

/** Registrar el documento del ERP de un archivo entregado: queda contabilizado, y sus vales también (EST-07). */
@Component({
  selector: 'conc-registrar-documento',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    Dialogo,
    MatDatepickerModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    Alerta,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-dialogo #marco titulo="Registrar el documento del ERP" [sobretitulo]="datos.archivo" [ocupado]="guardando()" [error]="error()">
        <conc-alerta papel="advertencia" variante="linea" titulo="No se puede deshacer" class="irreversible">
          El archivo queda contabilizado y ya no se puede anular. Sus vales quedan contabilizados con este documento.
        </conc-alerta>
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>Número de documento (obligatorio)</mat-label>
          <input matInput formControlName="numero" maxlength="100" />
          @if (numero.touched && numero.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba el número de documento que dio el ERP: es obligatorio.</mat-error>
          }
        </mat-form-field>
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>Fecha de importación (obligatorio)</mat-label>
          <input matInput [matDatepicker]="calendarioFecha" formControlName="fecha" placeholder="dd/mm/aaaa" />
          <mat-datepicker-toggle matIconSuffix [for]="calendarioFecha" />
          <mat-datepicker #calendarioFecha />
          @if (fecha.touched && fecha.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Elija la fecha en que el ERP lo importó: es obligatoria.</mat-error>
          }
        </mat-form-field>
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" [disabled]="guardando()" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit" [disabled]="guardando()" [disabledInteractive]="true">
            {{ guardando() ? 'Registrando…' : 'Registrar' }}
          </button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
})
export class RegistrarDocumento {
  private readonly dialogo = inject<MatDialogRef<RegistrarDocumento, DocumentoDelErp>>(MatDialogRef);
  /** El archivo al que se registra el documento, en el sobretítulo: hay varios en la página (F8, AP-476). */
  protected readonly datos = inject<DatosDelRegistro>(MAT_DIALOG_DATA);

  protected readonly numero = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(100)],
  });
  protected readonly fecha = new FormControl<Date | null>(null, { validators: [Validators.required] });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ numero: this.numero, fecha: this.fecha });

  protected readonly guardando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  protected async confirmar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const numero = this.numero.value.trim();
    if (this.formulario.invalid || numero === '') {
      this.formulario.markAllAsTouched();
      return;
    }
    const documento = { numeroDocumentoErp: numero, fechaImportacion: aFechaDeLaApi(this.fecha.value) };
    this.guardando.set(true);
    this.error.set(null);
    try {
      await this.datos.guardar(documento);
      this.dialogo.close(documento);
    } catch (error) {
      this.error.set(error as Diagnostico);
      this.guardando.set(false);
    }
  }
}
