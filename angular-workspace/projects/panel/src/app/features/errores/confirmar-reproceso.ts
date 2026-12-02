import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

/** DLG-02: confirma el alcance del reproceso antes de lanzarlo (RF-044). */
@Component({
  selector: 'conc-confirmar-reproceso',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>Reprocesar los pendientes</h2>
    <mat-dialog-content>
      <p>
        Se volverán a cruzar los {{ pendientes }} errores pendientes, salvo los rechazos del liquidador, con el último
        reporte de cuentas por cobrar cargado. Lo ya conciliado no cambia y la ecuación de control se vuelve a calcular.
      </p>
      <p>Si caja registró algo después del último reporte, cárguelo antes en la ingesta.</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="false">Cancelar</button>
      <button mat-flat-button type="button" [mat-dialog-close]="true">Reprocesar</button>
    </mat-dialog-actions>
  `,
})
export class ConfirmarReproceso {
  protected readonly pendientes = inject<number>(MAT_DIALOG_DATA);
}
