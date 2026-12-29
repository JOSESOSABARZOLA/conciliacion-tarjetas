import { Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { ConfirmacionEnBloque, ResumenEstadoDeCuenta } from '../../core/api/contrato';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';

/**
 * La etapa 2 del corte, lo primero del estado de cuenta (AP-372): cuántas liquidaciones esperan una decisión, cuántas
 * cuadran al centavo con su monto, y «Confirmar las N que cuadran» para quien opera. Ámbar mientras falte decidir;
 * verde, con el paso siguiente, con la etapa lista. Todas las cifras son del backend.
 */
@Component({
  selector: 'conc-etapa-banco',
  imports: [ImportesLegiblesPipe, Icono, ImportePipe, MatButtonModule, RouterLink],
  templateUrl: './etapa-banco.html',
  styleUrl: './etapa-banco.scss',
})
export class EtapaBanco {
  readonly resumen = input.required<ResumenEstadoDeCuenta>();
  readonly corteId = input.required<number>();
  readonly puedeOperar = input(false);
  readonly trabajando = input(false);
  /** Si la acción de la etapa es la principal de la pantalla (N03). */
  readonly conPrincipal = input(true);
  /** Si el corte ya se concilió con las cuentas por cobrar: con alguna por revisar, no se manda a conciliar otra vez. */
  readonly conciliado = input(false);
  /** Las que no entraron en el último bloque, con su motivo. */
  readonly omitidos = input<ConfirmacionEnBloque['omitidos']>([]);

  readonly confirmarLasQueCuadran = output<void>();
  readonly revisarUnaPorUna = output<void>();
}
