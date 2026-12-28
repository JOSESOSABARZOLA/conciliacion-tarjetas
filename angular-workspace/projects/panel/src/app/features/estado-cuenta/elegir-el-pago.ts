import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, FormRecord, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { LiquidacionContraEstadoDeCuenta, MovimientoDeEstadoDeCuenta } from '../../core/api/contrato';
import { EstadoDeCuentaApi } from '../../core/api/estado-de-cuenta-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Importe } from '../../shared/importe/importe';
import { FormularioDelPaso, PasoDeDecision } from '../../shared/paso-de-decision/paso-de-decision';

/**
 * Elegir el pago de una liquidación con varias acreditaciones posibles (OPA-085; AP-296), dentro de su panel (M07): uno o
 * varios de sus créditos, también cuando el liquidador partió el pago en varios depósitos. El cálculo de la liquidación
 * está encima, en el panel. La pantalla no suma lo elegido (R-10): si no suma lo que se debía pagar, el backend pide la
 * justificación y dice la diferencia.
 */
@Component({
  selector: 'conc-elegir-el-pago',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FechaPipe,
    Icono,
    Importe,
    ImportePipe,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    PasoDeDecision,
    ReactiveFormsModule,
  ],
  template: `
    <form [formGroup]="formulario" (ngSubmit)="elegir()">
      <conc-paso-de-decision
        titulo="Elegir el pago"
        accion="Elegir como pago"
        [guardando]="guardando()"
        [error]="fallo()"
        (cancelar)="cancelar.emit()"
      >
        <p>
          Valor a pagar: <strong>{{ linea().valorEsperado | importe }}</strong>. Marque el crédito que es el pago. Si el
          liquidador lo partió en varios depósitos, márquelos todos: la fecha de pago será la del último. Si ninguno lo es,
          pulse «Cancelar» y elija «Ninguno es el pago».
        </p>
        <fieldset
          class="creditos"
          [attr.aria-invalid]="sinEleccion() ? 'true' : null"
          [attr.aria-describedby]="sinEleccion() ? 'sin-eleccion' : null"
        >
          <legend class="solo-lector">Créditos posibles</legend>
          <div class="caja-tabla">
            <table class="tabla tabla--financiera">
              <caption class="solo-lector">Los créditos del estado de cuenta que pueden ser el pago de esta liquidación</caption>
              <thead>
                <tr>
                  <th scope="col">Crédito del</th>
                  <th scope="col" class="numero">Monto (USD)</th>
                </tr>
              </thead>
              <tbody>
                @for (credito of creditos(); track credito.partidaId) {
                  <tr [class.elegida]="marcas[credito.partidaId].value">
                    <td>
                      <mat-checkbox [formControl]="marcas[credito.partidaId]" [aria-label]="nombreDelCredito(credito)">
                        {{ credito.fecha | fecha }} · <span class="mono">{{ credito.documento ?? 'sin documento' }}</span>
                      </mat-checkbox>
                      <!-- Debajo, y no en otra columna: el monto, que es lo que decide, siempre a la vista -->
                      <span class="concepto">{{ credito.concepto ?? '—' }}</span>
                    </td>
                    <td class="numero"><conc-importe [valor]="credito.monto" [moneda]="false" /></td>
                  </tr>
                }
              </tbody>
              @if (linea().creditos; as posibles) {
                <!-- La suma y la diferencia de todos los posibles, del servidor: la de lo elegido no la calcula el panel -->
                <tfoot>
                  <tr>
                    <th scope="row">Suma de todos los posibles</th>
                    <td class="numero"><conc-importe [valor]="posibles.suma" [moneda]="false" /></td>
                  </tr>
                  <tr>
                    <th scope="row">Diferencia (suma − valor a pagar)</th>
                    <td class="numero"><conc-importe [valor]="posibles.diferencia" [moneda]="false" modo="diferencia" /></td>
                  </tr>
                </tfoot>
              }
            </table>
          </div>
          <!-- El error, dentro de su grupo: junto a las casillas y no junto al campo de abajo -->
          @if (sinEleccion()) {
            <p id="sin-eleccion" class="error-de-campo" role="alert"><conc-icono nombre="exclamacion" />Marque al menos un crédito: el que es el pago de esta liquidación.</p>
          }
        </fieldset>
        <mat-form-field appearance="outline" class="campo">
          <!-- Etiqueta corta, que no se corta a 390; la condición, en la ayuda (F49, AP-485) -->
          <mat-label>Justificación</mat-label>
          <textarea matInput formControlName="justificacion" rows="3" maxlength="500"></textarea>
          <mat-hint>{{ ayudaDeLaJustificacion }}</mat-hint>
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
    .creditos {
      min-width: 0;
      padding: 0;
      margin: 0 0 var(--conc-espacio-4);
      border: 0;
    }
    .tabla {
      margin: 0;
    }
    .tabla td,
    .tabla th {
      white-space: normal;
    }
    /* Alineado con el texto de la casilla */
    .concepto {
      display: block;
      padding: 0 0 var(--conc-espacio-2) var(--conc-espacio-10);
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
      overflow-wrap: anywhere;
    }
  `,
})
export class ElegirElPago implements FormularioDelPaso, OnInit {
  readonly linea = input.required<LiquidacionContraEstadoDeCuenta>();
  readonly cancelar = output<void>();
  /** Se eligió: el mensaje de lo hecho, para el panel. */
  readonly decidido = output<string>();

  private readonly api = inject(EstadoDeCuentaApi);
  private readonly marco = viewChild.required(PasoDeDecision);
  protected readonly ayudaDeLaJustificacion =
    'Obligatoria si lo elegido no suma el valor a pagar, aunque sea por un centavo.';
  protected readonly guardando = signal(false);
  protected readonly fallo = signal<Diagnostico | null>(null);
  protected readonly creditos = computed(() => this.linea().creditos?.movimientos ?? []);

  /** Una marca por cada crédito posible, por su id. */
  protected readonly marcas: Record<number, FormControl<boolean>> = {};
  protected readonly justificacion = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(500)] });
  private readonly grupoDeMarcas = new FormRecord<FormControl<boolean>>({});
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ justificacion: this.justificacion, creditos: this.grupoDeMarcas });
  protected readonly sinEleccion = signal(false);

  ngOnInit(): void {
    for (const credito of this.creditos()) {
      const marca = new FormControl(false, { nonNullable: true });
      this.marcas[credito.partidaId] = marca;
      this.grupoDeMarcas.addControl(String(credito.partidaId), marca);
    }
  }

  pedirSalida(salir: () => void, siSeQueda?: () => void): void {
    this.marco().pedirSalida(salir, siSeQueda);
  }

  perderiaTexto(): boolean {
    return this.marco().perderiaTexto();
  }

  /** El nombre de la casilla empieza por lo que se ve, la fecha (UXQ-02), y sigue con el documento y el monto. */
  protected nombreDelCredito(credito: MovimientoDeEstadoDeCuenta): string {
    return `${formatearFecha(credito.fecha)}, ${credito.documento ?? 'sin documento'}, ${formatearImporte(credito.monto)}`;
  }

  protected async elegir(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const partidas = this.creditos().map((credito) => credito.partidaId).filter((partida) => this.marcas[partida].value);
    this.sinEleccion.set(partidas.length === 0);
    if (this.sinEleccion() || this.justificacion.invalid) {
      return;
    }
    const texto = this.justificacion.value.trim();
    this.guardando.set(true);
    this.fallo.set(null);
    try {
      const tratada = await firstValueFrom(
        this.api.decidirAcreditacion(this.linea().liquidacionId, {
          decision: 'ELEGIR',
          partidas,
          ...(texto === '' ? {} : { justificacion: texto }),
        }),
      );
      // Sigue en «Guardando…» hasta que la pantalla ponga la liquidación al día y quite el paso
      this.decidido.emit(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    } catch (error) {
      this.fallo.set(diagnosticoDe(error));
      this.guardando.set(false);
    }
  }
}
