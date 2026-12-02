import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

/** DLG-08: confirma la declaración de sobrantes (RF-046; AP-225). */
@Component({
  selector: 'conc-confirmar-derivacion',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>Derivar a sobrante</h2>
    <mat-dialog-content>
      <p>
        {{ cantidad === 1 ? 'El vale elegido se declara sobrante' : 'Los ' + cantidad + ' vales elegidos se declaran sobrantes' }}:
        no tienen cruce ni cuenta por cobrar en ningún banco. Se registran con su texto contable para la plantilla de
        otras cuentas por pagar, y se pueden devolver a errores mientras no se exporten.
      </p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="false">Cancelar</button>
      <button mat-flat-button type="button" [mat-dialog-close]="true">Derivar</button>
    </mat-dialog-actions>
  `,
})
export class ConfirmarDerivacion {
  protected readonly cantidad = inject<number>(MAT_DIALOG_DATA);
}
