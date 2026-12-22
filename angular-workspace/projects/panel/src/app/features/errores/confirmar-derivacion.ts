import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { Dialogo } from '../../shared/dialogo/dialogo';

/** DLG-08: confirma la declaración de sobrantes (RF-046; AP-225). */
@Component({
  selector: 'conc-confirmar-derivacion',
  imports: [Dialogo, MatDialogModule, MatButtonModule],
  template: `
    <conc-dialogo #marco titulo="Derivar a sobrante">
      <p>
        {{ cantidad === 1 ? 'El vale elegido se declara sobrante' : 'Los ' + cantidad + ' vales elegidos se declaran sobrantes' }}:
        no tienen cruce ni cuenta por cobrar en ningún banco. Se registran con su texto contable para la plantilla de
        otras cuentas por pagar, y se pueden devolver a errores mientras no se exporten.
      </p>
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
        <button mat-flat-button type="button" [mat-dialog-close]="true">Derivar</button>
      </ng-container>
    </conc-dialogo>
  `,
})
export class ConfirmarDerivacion {
  protected readonly cantidad = inject<number>(MAT_DIALOG_DATA);
}
