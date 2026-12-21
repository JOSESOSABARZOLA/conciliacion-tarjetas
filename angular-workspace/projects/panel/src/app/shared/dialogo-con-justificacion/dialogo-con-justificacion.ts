import { Component, inject, signal } from '@angular/core';
import { Dialogo } from '../dialogo/dialogo';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Alerta } from '../alerta/alerta';
import { Diagnostico } from '../diagnostico/diagnostico';
import { Icono } from '../icono/icono';
import { abrirDialogo } from '../dialogo/abrir-dialogo';

/** El largo máximo del motivo, el mismo de los diálogos de hoy. */
const LARGO_DEL_MOTIVO = 500;

/** Lo que se va a hacer, sobre qué y con qué consecuencia (UX-02 04 UXC-10). */
export interface DatosDeJustificacion {
  /** La acción como título: «Rechazar el cruce»; con su identificador cuando quepa («Rechazar el cruce del vale 450021»). */
  titulo: string;
  /** Sobre qué se actúa, en el encabezado: «Liquidación 12345» o el nombre del archivo (F8, AP-476). */
  sobretitulo?: string;
  /** Qué pasa después, en una frase. */
  consecuencia: string;
  /** Sobre qué se actúa, ya formateado: «Vale 123 · USD 1.520,30» o «12 errores». */
  objeto?: readonly string[];
  /** El texto del botón: «Rechazar». */
  accion: string;
  /** Descarta, rechaza o anula: botón de peligro. */
  destructiva: boolean;
  /**
   * Si no se puede deshacer: la consecuencia va en una alerta de advertencia, «No se puede deshacer», antes del campo
   * (DESIGN.md, Ventanas · Confirmaciones; F9, AP-476). Solo donde la regla lo dice, no por ser destructiva.
   */
  irreversible?: boolean;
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
    Dialogo,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    Alerta,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-dialogo #marco [titulo]="datos.titulo" [sobretitulo]="datos.sobretitulo ?? null" [ocupado]="guardando()" [error]="error()">
        @if (datos.objeto?.length) {
          <ul class="objeto">
            @for (linea of datos.objeto; track $index) {
              <li>{{ linea }}</li>
            }
          </ul>
        }
        @if (datos.irreversible) {
          <conc-alerta papel="advertencia" variante="linea" titulo="No se puede deshacer" class="irreversible">{{
            datos.consecuencia
          }}</conc-alerta>
        } @else {
          <p>{{ datos.consecuencia }}</p>
        }
        <!-- «(obligatorio)» en la etiqueta y sin asterisco (DESIGN.md, Formularios; F13, AP-476). Va en cada campo y no en
             MAT_FORM_FIELD_DEFAULT_OPTIONS, que metía el campo de Material en la carga inicial (+106 kB) -->
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>{{ datos.etiqueta ?? 'Motivo' }} (obligatorio)</mat-label>
          <textarea matInput formControlName="motivo" rows="3" [maxlength]="largo" cdkFocusInitial></textarea>
          <mat-hint>Queda guardado en la auditoría.</mat-hint>
          @if (motivo.touched && motivo.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba el motivo: es obligatorio.</mat-error>
          }
        </mat-form-field>
        @if (datos.casilla; as casilla) {
          <mat-checkbox formControlName="confirma">{{ casilla.texto }}</mat-checkbox>
          @if (confirma.touched && confirma.invalid) {
            <p class="error-de-campo" role="alert"><conc-icono nombre="exclamacion" />{{ casilla.siFalta }}</p>
          }
        }
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" [disabled]="guardando()" (click)="marco.pedirCierre()">Cancelar</button>
          <button
            mat-flat-button
            type="submit"
            [class.boton-peligro]="datos.destructiva"
            [disabled]="guardando()"
            [disabledInteractive]="true"
          >
            {{ guardando() ? 'Guardando…' : datos.accion }}
          </button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    .objeto {
      margin: 0 0 var(--conc-espacio-3);
      padding-left: var(--conc-espacio-5);
      font-weight: var(--conc-peso-dato);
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
    this.error.set(null);
    try {
      await this.datos.guardar(texto);
      this.dialogo.close(texto);
    } catch (error) {
      this.error.set(esDiagnostico(error) ? error : { quePaso: 'No se pudo guardar.', porQue: null, queHacer: 'Vuelva a intentarlo.', detalles: [] });
    } finally {
      this.guardando.set(false);
    }
  }
}

function esDiagnostico(valor: unknown): valor is Diagnostico {
  return typeof valor === 'object' && valor !== null && 'quePaso' in valor && 'detalles' in valor;
}

/** Abre el diálogo y espera: el motivo si se hizo la acción; `null` si se canceló. */
export async function justificar(dialogo: MatDialog, datos: DatosDeJustificacion): Promise<string | null> {
  const respuesta: unknown = await abrirDialogo<DialogoConJustificacion, DatosDeJustificacion, string>(
    dialogo,
    DialogoConJustificacion,
    'mediano',
    datos,
  );
  return typeof respuesta === 'string' ? respuesta : null;
}
