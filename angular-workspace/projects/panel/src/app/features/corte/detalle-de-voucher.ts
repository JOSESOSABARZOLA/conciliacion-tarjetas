import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { TransaccionDelCorte } from '../../core/api/contrato';
import { nombreDelEstado } from './estados-del-voucher';

/**
 * SCR-007: el detalle de un voucher con lo que trae su fila. El cruce, los cálculos con su vigencia y la historia
 * llegan cuando la API publique el detalle del voucher (RIP-02).
 */
@Component({
  selector: 'conc-detalle-de-voucher',
  imports: [MatDialogModule, MatButtonModule],
  templateUrl: './detalle-de-voucher.html',
})
export class DetalleDeVoucher {
  protected readonly voucher = inject<TransaccionDelCorte>(MAT_DIALOG_DATA);
  protected readonly estado = nombreDelEstado(this.voucher.estado);
}
