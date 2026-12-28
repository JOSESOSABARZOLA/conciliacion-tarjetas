import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { ConfirmacionEnBloque, Dinero, LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { Icono } from '../../shared/icono/icono';

/**
 * Qué se confirma en bloque: todas las que cuadran, con el conteo y el monto del backend, o las elegidas, cada una con su
 * valor. El panel no suma: con elegidas no hay total. `confirmar` hace la petición.
 */
export type QueConfirmar =
  | { tipo: 'todas'; cuantas: number; monto: Dinero; confirmar: () => Promise<ConfirmacionEnBloque> }
  | {
      tipo: 'elegidas';
      lineas: readonly LiquidacionContraEstadoDeCuenta[];
      confirmar: () => Promise<ConfirmacionEnBloque>;
    };

/** Lo que devuelve el diálogo: lo que hizo el backend, o el error que respondió. Sin nada, se canceló. */
export type ResultadoDelBloque = { hecho: ConfirmacionEnBloque } | { error: unknown };

/**
 * Confirmar en bloque las liquidaciones que cuadran al centavo (OPA-087; RB-49; AP-372). Quien confirma declara que
 * revisó el estado de cuenta: sin marcarlo no se puede confirmar. Mientras se confirma, el diálogo no se cierra.
 */
@Component({
  selector: 'conc-confirmar-en-bloque',
  imports: [Dialogo, ImportePipe, ReactiveFormsModule, MatButtonModule, MatCheckboxModule, Icono],
  template: `
    <conc-dialogo #marco [titulo]="titulo" [ocupado]="confirmando()">
      <p>
        Cada una queda conciliada con el banco y registrada a su nombre en la auditoría. Las que tienen otro monto o varias
        acreditaciones no entran.
      </p>
      @if (datos.tipo === 'todas') {
        <dl class="datos">
          <dt>Liquidaciones</dt>
          <dd>{{ datos.cuantas }}</dd>
          <dt>Valor a pagar</dt>
          <dd class="importe">{{ datos.monto | importe }}</dd>
          <dt>Acreditado según el banco</dt>
          <dd class="importe">{{ datos.monto | importe }}</dd>
          <dt>Diferencia</dt>
          <dd class="importe">{{ cero | importe }}</dd>
        </dl>
      } @else {
        <ul class="elegidas" aria-label="Liquidaciones elegidas">
          @for (linea of datos.lineas; track linea.liquidacionId) {
            <li>
              Liquidación {{ linea.numeroLiquidacion ?? linea.liquidacionId }} · valor a pagar
              <span class="importe">{{ linea.valorEsperado | importe }}</span> · acreditado
              <span class="importe">{{ linea.acreditacion?.monto | importe }}</span>
            </li>
          }
        </ul>
      }
      <mat-checkbox [formControl]="revisado">
        Revisé el estado de cuenta y confirmo que estos pagos corresponden a sus liquidaciones.
      </mat-checkbox>
      @if (sinRevisar()) {
        <p class="error-de-campo" role="alert"><conc-icono nombre="exclamacion" />Marque que revisó el estado de cuenta para confirmar.</p>
      }
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" [disabled]="confirmando()" (click)="marco.pedirCierre()">Cancelar</button>
        <button mat-flat-button type="button" [disabled]="confirmando()" (click)="confirmar()">
          {{ confirmando() ? 'Confirmando…' : cuantas === 1 ? 'Confirmar la liquidación' : 'Confirmar las ' + cuantas }}
        </button>
      </ng-container>
    </conc-dialogo>
  `,
  styles: `
    .datos {
      display: grid;
      grid-template-columns: auto auto;
      gap: var(--conc-espacio-1) var(--conc-espacio-6);
      justify-content: start;
    }
    .datos dd {
      margin: 0;
      font-weight: var(--conc-peso-semi);
    }
    .elegidas {
      max-height: 14rem;
      overflow: auto;
      padding-left: var(--conc-espacio-5);
    }
    .error {
      color: var(--conc-peligro);
    }
  `,
})
export class ConfirmarEnBloque {
  private readonly dialogo = inject<MatDialogRef<ConfirmarEnBloque, ResultadoDelBloque>>(MatDialogRef);
  protected readonly datos = inject<QueConfirmar>(MAT_DIALOG_DATA);
  protected readonly cero: Dinero = '0.00';
  protected readonly cuantas = this.datos.tipo === 'todas' ? this.datos.cuantas : this.datos.lineas.length;
  protected readonly titulo =
    this.cuantas === 1
      ? '¿Confirmar la liquidación?'
      : this.datos.tipo === 'todas'
        ? `¿Confirmar las ${this.cuantas} liquidaciones que cuadran?`
        : `¿Confirmar las ${this.cuantas} liquidaciones elegidas?`;

  protected readonly revisado = new FormControl(false, { nonNullable: true, validators: [Validators.requiredTrue] });
  protected readonly sinRevisar = signal(false);
  protected readonly confirmando = signal(false);

  protected async confirmar(): Promise<void> {
    if (!this.revisado.value) {
      this.sinRevisar.set(true);
      return;
    }
    this.sinRevisar.set(false);
    this.confirmando.set(true);
    try {
      this.dialogo.close({ hecho: await this.datos.confirmar() });
    } catch (error) {
      this.dialogo.close({ error });
    }
  }
}
