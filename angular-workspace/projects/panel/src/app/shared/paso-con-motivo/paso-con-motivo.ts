import { ChangeDetectionStrategy, Component, input, output, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Alerta } from '../alerta/alerta';
import { Diagnostico } from '../diagnostico/diagnostico';
import { Icono } from '../icono/icono';
import { FormularioDelPaso, PasoDeDecision } from '../paso-de-decision/paso-de-decision';

/** El largo máximo del motivo, el mismo de `conc-dialogo-con-justificacion`. */
const LARGO_DEL_MOTIVO = 500;

/** Lo que se decide del registro abierto en el panel, con los nombres de `DatosDeJustificacion`. */
export interface DatosDelPasoConMotivo {
  titulo: string;
  /** Qué pasa después, en una frase. */
  consecuencia: string;
  /** Los datos que cuentan para decidir, ya formateados. */
  objeto?: readonly string[];
  accion: string;
  destructiva: boolean;
  /** La consecuencia va en la advertencia «No se puede deshacer». */
  irreversible?: boolean;
  etiqueta?: string;
  /**
   * La llamada a la API, que pone la pantalla: devuelve lo que se hizo, en palabras. Si falla, rechaza con el diagnóstico
   * (`conDiagnostico()`) y el paso lo muestra sin perder el motivo.
   */
  guardar: (motivo: string) => Promise<string>;
}

/**
 * Aceptar, rechazar o anular el registro abierto en un panel lateral, con su motivo obligatorio (N12): lo que
 * `conc-dialogo-con-justificacion` hace en una ventana, como un paso dentro del panel.
 */
@Component({
  selector: 'conc-paso-con-motivo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta, Icono, MatFormFieldModule, MatInputModule, PasoDeDecision, ReactiveFormsModule],
  template: `
    <form [formGroup]="formulario" (ngSubmit)="decidir()">
      <conc-paso-de-decision
        [titulo]="datos().titulo"
        [accion]="datos().accion"
        [destructiva]="datos().destructiva"
        [guardando]="guardando()"
        [error]="error()"
        (cancelar)="cancelar.emit()"
      >
        @if (datos().objeto?.length) {
          <ul class="objeto">
            @for (linea of datos().objeto; track $index) {
              <li>{{ linea }}</li>
            }
          </ul>
        }
        @if (datos().irreversible) {
          <conc-alerta papel="advertencia" variante="linea" titulo="No se puede deshacer" class="irreversible">{{
            datos().consecuencia
          }}</conc-alerta>
        } @else {
          <p>{{ datos().consecuencia }}</p>
        }
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>{{ datos().etiqueta ?? 'Motivo' }} (obligatorio)</mat-label>
          <textarea matInput formControlName="motivo" rows="3" [maxlength]="largo"></textarea>
          <mat-hint>Queda guardado en la auditoría.</mat-hint>
          @if (motivo.touched && motivo.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba el motivo: es obligatorio.</mat-error>
          }
        </mat-form-field>
      </conc-paso-de-decision>
    </form>
  `,
  styles: `
    p {
      margin: 0 0 var(--conc-espacio-3);
    }
    .objeto {
      margin: 0 0 var(--conc-espacio-3);
      padding-left: var(--conc-espacio-5);
      font-weight: var(--conc-peso-dato);
    }
    .irreversible {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .campo {
      width: 100%;
      margin-bottom: var(--conc-espacio-3);
    }
  `,
})
export class PasoConMotivo implements FormularioDelPaso {
  readonly datos = input.required<DatosDelPasoConMotivo>();
  readonly cancelar = output<void>();
  /** Se decidió: el mensaje de lo hecho, para el panel. */
  readonly decidido = output<string>();

  private readonly marco = viewChild.required(PasoDeDecision);
  protected readonly largo = LARGO_DEL_MOTIVO;
  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(LARGO_DEL_MOTIVO)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo });
  protected readonly guardando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  pedirSalida(salir: () => void, siSeQueda?: () => void): void {
    this.marco().pedirSalida(salir, siSeQueda);
  }

  perderiaTexto(): boolean {
    return this.marco().perderiaTexto();
  }

  protected async decidir(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const texto = this.motivo.value.trim();
    if (this.formulario.invalid || texto === '') {
      this.motivo.setValue(texto);
      this.motivo.markAsTouched();
      return;
    }
    this.guardando.set(true);
    this.error.set(null);
    try {
      // Si sale bien, sigue en «Guardando…» hasta que la pantalla se pone al día y quita el paso
      this.decidido.emit(await this.datos().guardar(texto));
    } catch (error) {
      this.error.set(error as Diagnostico);
      this.guardando.set(false);
    }
  }
}
