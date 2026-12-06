import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { ArchivoRecibido, FilasObservadas } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';

/** Lo que recibe el diálogo: el archivo de la fila y si quien mira puede anular. */
export interface DatosDelDetalle {
  archivo: ArchivoRecibido;
  liquidador: string;
  puedeAnular: boolean;
}

/** SCR-004: el detalle de un archivo recibido, su descarga y su anulación (provisional hasta Q-65). */
@Component({
  selector: 'conc-detalle-de-archivo',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    FechaHoraPipe,
    ImportePipe,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  templateUrl: './detalle-de-archivo.html',
})
export class DetalleDeArchivo {
  protected readonly datos = inject<DatosDelDetalle>(MAT_DIALOG_DATA);
  private readonly dialogo = inject<MatDialogRef<DetalleDeArchivo, boolean>>(MatDialogRef);
  private readonly archivos = inject(ArchivosApi);

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo });
  protected readonly anulando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly descarga = this.archivos.contenido(this.datos.archivo.id);
  /** Las filas que la lectura dejó observadas o apartadas, tal como llegaron (OPA-082; AP-276). */
  protected readonly filas = signal<FilasObservadas | null>(null);

  constructor() {
    void this.cargarFilas();
  }

  protected tipo(tipo: string): string {
    return tipo === 'APARTADA' ? 'Apartada' : 'Observada';
  }

  /** «COLUMNA: valor; COLUMNA: valor», como llegó. */
  protected contenido(fila: FilasObservadas['filas'][number]): string {
    return fila.contenido.map((celda) => `${celda.columna}: ${celda.valor ?? ''}`).join('; ');
  }

  private async cargarFilas(): Promise<void> {
    try {
      this.filas.set(await firstValueFrom(this.archivos.filasObservadas(this.datos.archivo.id)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected sePuedeAnular(): boolean {
    return this.datos.puedeAnular && this.datos.archivo.estado !== 'ANULADO';
  }

  protected async anular(): Promise<void> {
    if (this.motivo.invalid || this.motivo.value.trim() === '') {
      this.motivo.markAsTouched();
      return;
    }
    this.anulando.set(true);
    this.error.set(null);
    try {
      await firstValueFrom(this.archivos.anular(this.datos.archivo.id, this.motivo.value.trim()));
      this.dialogo.close(true);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.anulando.set(false);
    }
  }
}
