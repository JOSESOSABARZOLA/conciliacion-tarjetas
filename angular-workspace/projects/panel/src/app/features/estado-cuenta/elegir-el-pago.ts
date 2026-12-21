import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LiquidacionContraEstadoDeCuenta, MovimientoDeEstadoDeCuenta } from '../../core/api/contrato';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';
import { Icono } from '../../shared/icono/icono';
import { Importe } from '../../shared/importe/importe';
import { CalculoDeLaLiquidacion } from './calculo-de-la-liquidacion';

/** Lo elegido: los créditos que son el pago y, si lo hay, por qué se acepta la diferencia. */
export interface PagoElegido {
  partidas: number[];
  justificacion?: string;
}

/**
 * Elegir el pago de una liquidación con varias acreditaciones posibles (OPA-085; AP-296): uno o varios de sus créditos,
 * también cuando el liquidador partió el pago en varios depósitos. La liquidación y su cálculo van encima de la tabla de
 * créditos, con sus importes alineados (UXM-20; F29, AP-489). La pantalla no suma lo elegido (R-10): si no suma lo
 * que se debía pagar, el backend pide la justificación y dice la diferencia.
 */
@Component({
  selector: 'conc-elegir-el-pago',
  imports: [
    Dialogo,
    FechaPipe,
    CalculoDeLaLiquidacion,
    Importe,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="elegir()">
      <conc-dialogo #marco titulo="Elegir el pago" [sobretitulo]="sobretitulo">
        <p>
          Marque el crédito que es el pago de esta liquidación. Si el liquidador partió el pago en varios depósitos,
          márquelos todos: la fecha de pago será la del último.
        </p>
        <section class="liquidacion" aria-labelledby="titulo-de-la-liquidacion">
          <h3 id="titulo-de-la-liquidacion" class="titulo-seccion">La liquidación (USD)</h3>
          <conc-calculo-de-la-liquidacion
            [sumas]="linea.sumas"
            [valorAPagar]="linea.valorEsperado"
            [digitos]="linea.numeroLiquidacion5d"
            forma="cuadricula"
          />
        </section>
        <fieldset
          class="creditos"
          [attr.aria-invalid]="sinEleccion() ? 'true' : null"
          [attr.aria-describedby]="sinEleccion() ? 'sin-eleccion' : null"
        >
          <legend class="titulo-seccion">Créditos posibles</legend>
          <div class="caja-tabla">
            <table class="tabla tabla--financiera">
              <caption class="solo-lector">Los créditos del estado de cuenta que pueden ser el pago de esta liquidación</caption>
              <thead>
                <tr>
                  <th scope="col">Crédito del</th>
                  <th scope="col">Documento</th>
                  <th scope="col" class="numero">Monto (USD)</th>
                  <th scope="col">Concepto</th>
                </tr>
              </thead>
              <tbody>
                @for (credito of linea.creditos?.movimientos ?? []; track credito.partidaId) {
                  <tr [class.elegida]="marcas[credito.partidaId].value">
                    <td>
                      <mat-checkbox [formControl]="marcas[credito.partidaId]" [aria-label]="nombreDelCredito(credito)">
                        {{ credito.fecha | fecha }}
                      </mat-checkbox>
                    </td>
                    <td class="mono">{{ credito.documento ?? 'sin documento' }}</td>
                    <td class="numero"><conc-importe [valor]="credito.monto" [moneda]="false" /></td>
                    <td>{{ credito.concepto ?? '—' }}</td>
                  </tr>
                }
              </tbody>
              @if (linea.creditos; as creditos) {
                <!-- La suma y la diferencia de todos los posibles, del servidor: la de lo elegido no la calcula el panel -->
                <tfoot>
                  <tr>
                    <th scope="row" colspan="2">Suma de todos los posibles</th>
                    <td class="numero"><conc-importe [valor]="creditos.suma" [moneda]="false" /></td>
                    <td></td>
                  </tr>
                  <tr>
                    <th scope="row" colspan="2">Diferencia (suma − valor a pagar)</th>
                    <td class="numero"><conc-importe [valor]="creditos.diferencia" [moneda]="false" modo="diferencia" /></td>
                    <td></td>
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
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit">Elegir como pago</button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    /* La liquidación arriba y sus créditos debajo, a todo el ancho: el concepto se lee entero (UXM-20) */
    .liquidacion {
      margin-bottom: var(--conc-espacio-4);
    }
    .creditos {
      min-width: 0;
      padding: 0;
      margin: 0 0 var(--conc-espacio-4);
      border: 0;
    }
    .creditos legend {
      padding: 0;
    }
    .tabla {
      margin: var(--conc-espacio-2) 0 0;
    }
  `,
})
export class ElegirElPago {
  protected readonly ayudaDeLaJustificacion =
    'Obligatoria si lo elegido no suma el valor a pagar. Tolerancia cero: una diferencia, aunque sea de un centavo, ' +
    'se acepta con su justificación.';
  private readonly dialogo = inject<MatDialogRef<ElegirElPago, PagoElegido>>(MatDialogRef);
  protected readonly linea = inject<LiquidacionContraEstadoDeCuenta>(MAT_DIALOG_DATA);
  /** La liquidación y lo que se debía pagar, en el encabezado (F8, AP-476). */
  protected readonly sobretitulo =
    `Liquidación ${this.linea.numeroLiquidacion ?? this.linea.liquidacionId} · valor a pagar ` +
    formatearImporte(this.linea.valorEsperado);

  /** Una marca por cada crédito posible, por su id. */
  protected readonly marcas: Record<number, FormControl<boolean>> = Object.fromEntries(
    (this.linea.creditos?.movimientos ?? []).map((credito) => [
      credito.partidaId,
      new FormControl(false, { nonNullable: true }),
    ]),
  );
  protected readonly justificacion = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(500)] });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({
    justificacion: this.justificacion,
    creditos: new FormGroup(this.marcas),
  });
  protected readonly sinEleccion = signal(false);

  /** El nombre de la casilla empieza por lo que se ve, la fecha (UXQ-02), y sigue con el documento y el monto. */
  protected nombreDelCredito(credito: MovimientoDeEstadoDeCuenta): string {
    return `${formatearFecha(credito.fecha)}, ${credito.documento ?? 'sin documento'}, ${formatearImporte(credito.monto)}`;
  }

  protected elegir(): void {
    const partidas = Object.entries(this.marcas)
      .filter(([, marca]) => marca.value)
      .map(([partida]) => Number(partida));
    this.sinEleccion.set(partidas.length === 0);
    if (this.sinEleccion() || this.justificacion.invalid) {
      return;
    }
    const texto = this.justificacion.value.trim();
    this.dialogo.close(texto === '' ? { partidas } : { partidas, justificacion: texto });
  }
}
