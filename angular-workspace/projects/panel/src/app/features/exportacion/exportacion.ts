import { Component, computed, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ArchivoAlErp } from '../../core/api/contrato';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { mensajeDeError } from '../../core/http/problema';

/** El archivo de cuentas por cobrar para el ERP de un corte: generarlo y descargarlo (HU-043). */
@Component({
  selector: 'conc-exportacion',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatCheckboxModule,
    MatButtonModule,
  ],
  templateUrl: './exportacion.html',
})
export class Exportacion {
  private readonly exportaciones = inject(ExportacionesApi);

  /** El corte de la ruta {@code exportacion/:corteId}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly fechaContable = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly confirmarParcial = new FormControl(false, { nonNullable: true });
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({
    fechaContable: this.fechaContable,
    confirmarParcial: this.confirmarParcial,
  });
  protected readonly archivos = signal<ArchivoAlErp[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly enviando = signal(false);

  protected rutaDelArchivo(id: number): string {
    return this.exportaciones.rutaDelArchivo(id);
  }

  protected async generar(): Promise<void> {
    if (this.fechaContable.invalid) {
      this.fechaContable.markAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      const generada = await firstValueFrom(
        this.exportaciones.generar(this.corte(), this.fechaContable.value, this.confirmarParcial.value),
      );
      this.archivos.set(generada.archivos);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    } finally {
      this.enviando.set(false);
    }
  }
}
