import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { CandidataDeCruce, CrucePropuesto } from '../../core/api/contrato';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';

/** Lo que recibe el diálogo: el cruce y sus candidatas. */
export interface DatosDeLaEleccion {
  cruce: CrucePropuesto;
  candidatas: CandidataDeCruce[];
}

/**
 * Elegir con qué cuenta por cobrar se cruza un vale, entre la propuesta y sus candidatas alternas (CA-020-03). Devuelve
 * el id de la cuenta por cobrar elegida.
 */
@Component({
  selector: 'conc-elegir-candidata',
  imports: [MatDialogModule, MatButtonModule, FechaPipe, ImportePipe],
  template: `
    <h2 mat-dialog-title>Elegir la cuenta por cobrar</h2>
    <mat-dialog-content>
      <p>
        Vale del lote {{ datos.cruce.vale.lote ?? '—' }}, voucher {{ datos.cruce.vale.voucher ?? '—' }}, del
        {{ datos.cruce.vale.fecha | fecha }}, por {{ datos.cruce.vale.valor | importe }}, con la autorización
        {{ datos.cruce.vale.autorizacion ?? '—' }}.
      </p>
      <p>Todas tienen su lote, su voucher y su valor. El vale y la cuenta por cobrar no se modifican.</p>
      <table class="tabla">
        <caption>Cuentas por cobrar que se pueden cruzar con el vale</caption>
        <thead>
          <tr>
            <th scope="col">Elegir</th>
            <th scope="col">Asiento</th>
            <th scope="col">Fecha</th>
            <th scope="col">Autorización</th>
            <th scope="col">No coincide</th>
          </tr>
        </thead>
        <tbody>
          @for (candidata of datos.candidatas; track candidata.cuentaPorCobrar.partidaId) {
            <tr>
              <td>
                <input
                  type="radio"
                  name="candidata"
                  [attr.aria-label]="'Elegir el asiento ' + (candidata.cuentaPorCobrar.asiento ?? candidata.cuentaPorCobrar.partidaId)"
                  [checked]="elegida() === candidata.cuentaPorCobrar.partidaId"
                  (change)="elegida.set(candidata.cuentaPorCobrar.partidaId)"
                />
              </td>
              <td>
                {{ candidata.cuentaPorCobrar.asiento ?? '—' }}
                @if (candidata.propuesta) {
                  <span>(la propuesta)</span>
                }
              </td>
              <td>{{ candidata.cuentaPorCobrar.fecha | fecha }}</td>
              <td>{{ candidata.cuentaPorCobrar.autorizacion ?? '—' }}</td>
              <td>{{ candidata.noCoinciden.length === 0 ? 'Nada' : candidata.noCoinciden.join(', ') }}</td>
            </tr>
          }
        </tbody>
      </table>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancelar</button>
      <button mat-flat-button type="button" (click)="cruzar()">Cruzar con la elegida</button>
    </mat-dialog-actions>
  `,
})
export class ElegirCandidata {
  private readonly dialogo = inject<MatDialogRef<ElegirCandidata, number>>(MatDialogRef);
  protected readonly datos = inject<DatosDeLaEleccion>(MAT_DIALOG_DATA);

  /** Empieza en la propuesta: elegir es cambiarla. */
  protected readonly elegida = signal(this.datos.cruce.cuentaPorCobrar.partidaId);

  protected cruzar(): void {
    this.dialogo.close(this.elegida());
  }
}
