import { ChangeDetectionStrategy, Component, inject, input, output, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { ErrorDeConciliacion, ImporteAlErp } from '../../core/api/contrato';
import { ErroresApi } from '../../core/api/errores-api';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Importe } from '../../shared/importe/importe';
import { FormularioDelPaso, PasoDeDecision } from '../../shared/paso-de-decision/paso-de-decision';
import { aplicarAlError } from './aplicar-al-error';

/**
 * Aceptar la diferencia de valor de un vale con su cuenta por cobrar de AX (AP-367; AP-277), dentro de su rastro (M07):
 * la analista elige qué importe va al archivo del ERP y justifica la decisión, las dos cosas obligatorias. El rastro ya
 * muestra las cifras: aquí solo van las que se eligen y la diferencia.
 */
@Component({
  selector: 'conc-aceptar-diferencia',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, Importe, ImportePipe, MatFormFieldModule, MatInputModule, MatRadioModule, PasoDeDecision, ReactiveFormsModule],
  template: `
    <form [formGroup]="formulario" (ngSubmit)="confirmar()">
      <conc-paso-de-decision
        titulo="Aceptar la diferencia"
        accion="Aceptar la diferencia"
        [guardando]="guardando()"
        [error]="fallo()"
        (cancelar)="cancelar.emit()"
      >
        <p>
          El vale queda conciliado con esa cuenta por cobrar, con una diferencia de
          <strong><conc-importe [valor]="error().diferencia" modo="diferencia" /></strong>. Queda guardado quién la aceptó,
          cuándo y por qué.
        </p>
        <p id="importe-al-erp" class="pregunta">¿Qué importe va al archivo del ERP? (obligatorio)</p>
        <mat-radio-group formControlName="importeAlErp" aria-labelledby="importe-al-erp" class="opciones">
          <mat-radio-button value="VALE">El del vale, {{ error().valorBanco | importe }}: lo que pagó el banco</mat-radio-button>
          <mat-radio-button value="CXC"
            >El del ERP, {{ error().valorAx | importe }}: cierra exacta la cuenta por cobrar</mat-radio-button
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
      </conc-paso-de-decision>
    </form>
  `,
  styles: `
    p {
      margin: 0 0 var(--conc-espacio-3);
    }
    .pregunta {
      margin-bottom: var(--conc-espacio-1);
      font-weight: var(--conc-peso-semi);
    }
    .campo {
      width: 100%;
    }
    .opciones {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-1);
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
export class AceptarDiferencia implements FormularioDelPaso {
  readonly error = input.required<ErrorDeConciliacion>();
  readonly cancelar = output<void>();
  /** Se aceptó: el mensaje de lo hecho, para el rastro. */
  readonly decidido = output<string>();

  private readonly api = inject(ErroresApi);
  private readonly marco = viewChild.required(PasoDeDecision);
  protected readonly guardando = signal(false);
  protected readonly fallo = signal<Diagnostico | null>(null);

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
    const importe = this.importeAlErp.value;
    if (this.formulario.invalid || texto === '' || importe === null) {
      this.justificacion.setValue(texto);
      this.formulario.markAllAsTouched();
      return;
    }
    this.guardando.set(true);
    this.fallo.set(null);
    const fallo = await aplicarAlError(this.api, this.error().id, 'ACEPTAR_AJUSTE', texto, importe);
    if (fallo) {
      this.fallo.set(fallo);
      this.guardando.set(false);
      return;
    }
    // Sigue en «Guardando…» hasta que la pantalla ponga el rastro al día y quite el paso
    this.decidido.emit('Diferencia aceptada: el vale quedó conciliado.');
  }
}
