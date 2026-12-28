import { ChangeDetectionStrategy, Component, inject, input, output, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ErrorDeConciliacion } from '../../core/api/contrato';
import { ErroresApi } from '../../core/api/errores-api';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { FormularioDelPaso, PasoDeDecision } from '../../shared/paso-de-decision/paso-de-decision';
import { aplicarAlError } from './aplicar-al-error';

/**
 * Conciliar el vale de una partida en varias líneas con todas sus líneas de AX, con la justificación obligatoria
 * (AP-364; EXC-03). Lo decide la analista dentro del rastro, con las líneas a la vista (M07).
 */
@Component({
  selector: 'conc-conciliar-varias-lineas',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, ImportePipe, MatFormFieldModule, MatInputModule, PasoDeDecision, ReactiveFormsModule],
  template: `
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-paso-de-decision
        titulo="Conciliar con sus líneas del ERP"
        accion="Conciliar con sus líneas"
        [guardando]="guardando()"
        [error]="fallo()"
        (cancelar)="cancelar.emit()"
      >
        <p>
          El vale de {{ error().valorBanco | importe }} se concilia con todas las cuentas por cobrar del ERP con sus mismas
          llaves, que juntas suman {{ error().valorAx | importe }}. Hágalo solo si son el mismo cobro registrado en varias
          líneas.
        </p>
        <p>
          El vale va al archivo del ERP con una línea por cada cuenta por cobrar. Queda guardado quién lo decidió, cuándo y
          por qué.
        </p>
        <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
          <mat-label>Justificación (obligatorio)</mat-label>
          <textarea matInput formControlName="justificacion" rows="3" maxlength="500"></textarea>
          @if (justificacion.touched && justificacion.invalid) {
            <mat-error><conc-icono nombre="exclamacion" />Escriba por qué son el mismo cobro: es obligatorio.</mat-error>
          }
        </mat-form-field>
      </conc-paso-de-decision>
    </form>
  `,
  styles: `
    p {
      margin: 0 0 var(--conc-espacio-3);
    }
    .campo {
      width: 100%;
    }
  `,
})
export class ConciliarVariasLineas implements FormularioDelPaso {
  readonly error = input.required<ErrorDeConciliacion>();
  readonly cancelar = output<void>();
  /** Se concilió: el mensaje de lo hecho, para el rastro. */
  readonly decidido = output<string>();

  private readonly api = inject(ErroresApi);
  private readonly marco = viewChild.required(PasoDeDecision);
  protected readonly guardando = signal(false);
  protected readonly fallo = signal<Diagnostico | null>(null);
  protected readonly justificacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ justificacion: this.justificacion });

  pedirSalida(salir: () => void, siSeQueda?: () => void): void {
    this.marco().pedirSalida(salir, siSeQueda);
  }

  perderiaTexto(): boolean {
    return this.marco().perderiaTexto();
  }

  protected async confirmar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const texto = this.justificacion.value.trim();
    if (this.justificacion.invalid || texto === '') {
      this.justificacion.setValue(texto);
      this.justificacion.markAsTouched();
      return;
    }
    this.guardando.set(true);
    this.fallo.set(null);
    const fallo = await aplicarAlError(this.api, this.error().id, 'CONCILIAR_VARIAS_LINEAS', texto);
    if (fallo) {
      this.fallo.set(fallo);
      this.guardando.set(false);
      return;
    }
    // Sigue en «Guardando…» hasta que la pantalla ponga el rastro al día y quite el paso
    this.decidido.emit('El vale quedó conciliado con sus líneas del ERP.');
  }
}
