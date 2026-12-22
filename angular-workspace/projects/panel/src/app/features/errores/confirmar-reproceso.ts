import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { Dialogo } from '../../shared/dialogo/dialogo';

/** DLG-02: confirma el alcance del reproceso antes de lanzarlo (RF-044). */
@Component({
  selector: 'conc-confirmar-reproceso',
  imports: [Dialogo, MatDialogModule, MatButtonModule],
  template: `
    <conc-dialogo #marco titulo="Reprocesar los pendientes">
      <p>
        Se volverán a cruzar los {{ pendientes }} errores pendientes, salvo los rechazos del liquidador, con el último
        reporte de cuentas por cobrar cargado. Lo ya conciliado no cambia y la ecuación de control se vuelve a calcular.
      </p>
      <p>Si caja registró algo después del último reporte, cárguelo antes en la ingesta.</p>
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
        <button mat-flat-button type="button" [mat-dialog-close]="true">Reprocesar</button>
      </ng-container>
    </conc-dialogo>
  `,
})
export class ConfirmarReproceso {
  protected readonly pendientes = inject<number>(MAT_DIALOG_DATA);
}
