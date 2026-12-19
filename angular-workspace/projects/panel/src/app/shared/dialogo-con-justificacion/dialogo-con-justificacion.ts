import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { Diagnostico, TarjetaDeDiagnostico } from '../diagnostico/diagnostico';
import { ANCHO_DE_DIALOGO } from '../medidas/medidas';

/** El largo máximo del motivo, el mismo de los diálogos de hoy. */
const LARGO_DEL_MOTIVO = 500;

/** Lo que se va a hacer, sobre qué y con qué consecuencia (UX-02 04 UXC-10). */
export interface DatosDeJustificacion {
  /** La acción como título: «Rechazar el cruce». */
  titulo: string;
  /** Qué pasa después, en una frase. */
  consecuencia: string;
  /** Sobre qué se actúa, ya formateado: «Vale 123 · USD 1.520,30» o «12 errores». */
  objeto?: readonly string[];
  /** El texto del botón: «Rechazar». */
  accion: string;
  /** Descarta, rechaza o anula: botón de peligro. */
  destructiva: boolean;
  /** La etiqueta del campo; por omisión, «Motivo». */
  etiqueta?: string;
  /** El largo máximo del motivo, si la API admite otro; por omisión, 500. */
  largo?: number;
  /** Una casilla que hay que marcar para hacer la acción («Confirmo que el ERP no importó este archivo»). */
  casilla?: { texto: string; siFalta: string };
  /**
   * La acción, que pone la pantalla: recibe el motivo y llama a la API. Si falla, rechaza con el diagnóstico
   * (`diagnosticoDe()`) y el diálogo lo muestra sin perder lo escrito. Sin ella, el diálogo solo devuelve el motivo.
   */
  guardar?: (motivo: string) => Promise<void>;
}

/**
 * UXC-10: el diálogo común para descartar, rechazar, anular, devolver, aceptar una diferencia o decir «ninguno es el
 * pago», con el motivo obligatorio que queda en la auditoría (UXR-10; UXA-22). No llama a la API: la llamada la pone la
 * pantalla en `guardar`. Mientras guarda, el botón dice «Guardando…», conserva el foco y Escape no cierra.
 */
@Component({
  selector: 'conc-dialogo-con-justificacion',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    TarjetaDeDiagnostico,
  ],
  template: `
    <h2 mat-dialog-title>{{ datos.titulo }}</h2>
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <mat-dialog-content>
        @if (datos.objeto?.length) {
          <ul class="objeto">
            @for (linea of datos.objeto; track $index) {
              <li>{{ linea }}</li>
            }
          </ul>
        }
        <p>{{ datos.consecuencia }}</p>
        <mat-form-field appearance="outline" class="campo">
          <mat-label>{{ datos.etiqueta ?? 'Motivo' }} (obligatorio)</mat-label>
          <textarea matInput formControlName="motivo" rows="3" [maxlength]="largo" cdkFocusInitial></textarea>
          <mat-hint>Queda guardado en la auditoría.</mat-hint>
          @if (motivo.touched && motivo.invalid) {
            <mat-error>Escriba el motivo.</mat-error>
          }
        </mat-form-field>
        @if (datos.casilla; as casilla) {
          <mat-checkbox formControlName="confirma">{{ casilla.texto }}</mat-checkbox>
          @if (confirma.touched && confirma.invalid) {
            <p class="falta-la-casilla" role="alert">{{ casilla.siFalta }}</p>
          }
        }
        @if (error(); as diagnostico) {
          <conc-diagnostico [diagnostico]="diagnostico" />
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" [disabled]="guardando()" (click)="cancelar()">Cancelar</button>
        <button
          mat-flat-button
          type="submit"
          [class.boton-peligro]="datos.destructiva"
          [disabled]="guardando()"
          [disabledInteractive]="true"
        >
          {{ guardando() ? 'Guardando…' : datos.accion }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    .objeto {
      margin: 0 0 var(--conc-espacio-3);
      padding-left: var(--conc-espacio-5);
      font-weight: var(--conc-peso-dato);
    }
    .falta-la-casilla {
      margin: var(--conc-espacio-1) 0 0;
      color: var(--conc-peligro);
    }
  `,
})
export class DialogoConJustificacion {
  private readonly dialogo = inject<MatDialogRef<DialogoConJustificacion, string>>(MatDialogRef);
  protected readonly datos = inject<DatosDeJustificacion>(MAT_DIALOG_DATA);
  protected readonly largo = this.datos.largo ?? LARGO_DEL_MOTIVO;

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(this.largo)],
  });
  /** La casilla, solo si la acción la pide. */
  protected readonly confirma = new FormControl(false, {
    nonNullable: true,
    validators: this.datos.casilla ? [Validators.requiredTrue] : [],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo, confirma: this.confirma });
  protected readonly guardando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  protected cancelar(): void {
    this.dialogo.close();
  }

  protected async confirmar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const texto = this.motivo.value.trim();
    if (this.formulario.invalid || texto === '') {
      this.motivo.markAsTouched();
      this.confirma.markAsTouched();
      return;
    }
    if (!this.datos.guardar) {
      this.dialogo.close(texto);
      return;
    }
    this.guardando.set(true);
    this.dialogo.disableClose = true;
    this.error.set(null);
    try {
      await this.datos.guardar(texto);
      this.dialogo.close(texto);
    } catch (error) {
      this.error.set(esDiagnostico(error) ? error : { quePaso: 'No se pudo guardar.', porQue: null, queHacer: 'Vuelva a intentarlo.', detalles: [] });
    } finally {
      this.guardando.set(false);
      this.dialogo.disableClose = false;
    }
  }
}

function esDiagnostico(valor: unknown): valor is Diagnostico {
  return typeof valor === 'object' && valor !== null && 'quePaso' in valor && 'detalles' in valor;
}

/** Abre el diálogo y espera: el motivo si se hizo la acción; `null` si se canceló. */
export async function justificar(dialogo: MatDialog, datos: DatosDeJustificacion): Promise<string | null> {
  const respuesta: unknown = await firstValueFrom(
    dialogo
      .open<DialogoConJustificacion, DatosDeJustificacion, string>(DialogoConJustificacion, { data: datos, width: ANCHO_DE_DIALOGO.mediano })
      .afterClosed(),
  );
  return typeof respuesta === 'string' ? respuesta : null;
}
