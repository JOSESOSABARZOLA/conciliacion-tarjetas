import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { CandidataDeCruce, CrucePropuesto } from '../../core/api/contrato';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Dialogo } from '../../shared/dialogo/dialogo';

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
  imports: [Dialogo, MatButtonModule, FechaPipe, ImportePipe],
  template: `
    <conc-dialogo #marco titulo="Elegir la cuenta por cobrar">
      <p>
        Vale {{ datos.cruce.vale.voucher ?? '—' }} del lote {{ datos.cruce.vale.lote ?? '—' }}, del
        {{ datos.cruce.vale.fecha | fecha }}, por {{ datos.cruce.vale.valor | importe }}, con la autorización
        {{ datos.cruce.vale.autorizacion ?? '—' }}.
      </p>
      <p>Todas tienen su lote, su número de vale y su valor. El vale y la cuenta por cobrar no se modifican.</p>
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
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
        <button mat-flat-button type="button" (click)="cruzar()">Cruzar con la elegida</button>
      </ng-container>
    </conc-dialogo>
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
