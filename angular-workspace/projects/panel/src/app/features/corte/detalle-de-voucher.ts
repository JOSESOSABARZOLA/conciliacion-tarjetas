import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { TransaccionDelCorte } from '../../core/api/contrato';

/**
 * SCR-007: el detalle de un voucher con lo que trae su fila. El cruce, los cálculos con su vigencia y la historia
 * llegan cuando la API publique el detalle del voucher (RIP-02).
 */
@Component({
  selector: 'conc-detalle-de-voucher',
  imports: [
    EtiquetaDeEstado,
    ImportePipe,
    MatDialogModule,
    MatButtonModule,
  ],
  templateUrl: './detalle-de-voucher.html',
})
export class DetalleDeVoucher {
  protected readonly voucher = inject<TransaccionDelCorte>(MAT_DIALOG_DATA);
}
