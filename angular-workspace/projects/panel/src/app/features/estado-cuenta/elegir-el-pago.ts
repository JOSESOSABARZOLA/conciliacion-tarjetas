import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { formatearImporte } from '../../shared/formato/formatos';
import { Icono } from '../../shared/icono/icono';

/** Lo elegido: los créditos que son el pago y, si lo hay, por qué se acepta la diferencia. */
export interface PagoElegido {
  partidas: number[];
  justificacion?: string;
}

/**
 * Elegir el pago de una liquidación con varias acreditaciones posibles (OPA-085; AP-296): uno o varios de sus créditos,
 * también cuando el liquidador partió el pago en varios depósitos. La pantalla no suma lo elegido (R-10): si no suma lo
 * que se debía pagar, el backend pide la justificación y dice la diferencia.
 */
@Component({
  selector: 'conc-elegir-el-pago',
  imports: [
    Dialogo,
    FechaPipe,
    ImportePipe,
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
        <fieldset
          class="creditos"
          [attr.aria-invalid]="sinEleccion() ? 'true' : null"
          [attr.aria-describedby]="sinEleccion() ? 'sin-eleccion' : null"
        >
          <legend>Créditos posibles</legend>
          @for (credito of linea.creditos?.movimientos ?? []; track credito.partidaId) {
            <mat-checkbox [formControl]="marcas[credito.partidaId]">
              {{ credito.fecha | fecha }} · {{ credito.documento ?? 'sin documento' }} ·
              <span class="importe">{{ credito.monto | importe }}</span>
              @if (credito.concepto) {
                <span class="concepto">{{ credito.concepto }}</span>
              }
            </mat-checkbox>
          }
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
    .creditos {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-1);
      border: none;
      padding: 0;
      margin: 0 0 var(--conc-espacio-4);
    }
    .concepto {
      display: block;
      color: var(--conc-texto-secundario);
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
