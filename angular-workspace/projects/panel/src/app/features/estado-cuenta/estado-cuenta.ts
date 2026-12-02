import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  EstadoDeCuenta as EstadoDeCuentaDeLaApi,
  LiquidacionContraEstadoDeCuenta,
  ResultadoContraEstadoDeCuenta,
} from '../../core/api/contrato';
import { EstadoDeCuentaApi } from '../../core/api/estado-de-cuenta-api';
import { mensajeDeError } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { RechazarCruce } from './rechazar-cruce';

const NOMBRE_DEL_RESULTADO: Record<ResultadoContraEstadoDeCuenta, string> = {
  PROPUESTA: 'Propuesta: confirme o rechace',
  CONFIRMADA: 'Conciliada con el banco',
  RECHAZADA: 'Cruce rechazado',
  POR_CRUZAR: 'Por cruzar',
  CON_DIFERENCIA: 'Acreditación con otro monto',
  COLISION: 'Varias acreditaciones posibles',
  SIN_ACREDITACION: 'Sin acreditación',
  PENDIENTE_LEGITIMO: 'Pendiente legítimo: se paga el mes siguiente',
};

/**
 * SCR-011: las liquidaciones del corte frente al estado de cuenta del banco receptor (HU-041; RIP-03; AP-226).
 * Cruzar propone; una persona confirma o rechaza cada cruce (D-3). Reglas provisionales hasta Q-98, Q-38 y Q-113.
 */
@Component({
  selector: 'conc-estado-cuenta',
  imports: [RouterLink, MatButtonModule],
  templateUrl: './estado-cuenta.html',
})
export class EstadoCuenta implements OnInit {
  private readonly api = inject(EstadoDeCuentaApi);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code cortes/:corteId/estado-cuenta}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly vista = signal<EstadoDeCuentaDeLaApi | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly aviso = signal<string | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.cargar();
  }

  protected nombreDelResultado(resultado: ResultadoContraEstadoDeCuenta): string {
    return NOMBRE_DEL_RESULTADO[resultado];
  }

  protected async cruzar(): Promise<void> {
    await this.hacer(async () => {
      const resumen = await firstValueFrom(this.api.cruzar(this.corte()));
      this.aviso.set(
        `${resumen.propuestas} ${resumen.propuestas === 1 ? 'cruce propuesto' : 'cruces propuestos'} por confirmar.`,
      );
    });
  }

  protected async confirmar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    await this.hacer(async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number));
      this.aviso.set(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    });
  }

  protected async rechazar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<RechazarCruce, void, string>(RechazarCruce, { width: '36rem' }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.api.rechazar(linea.cruceBancarioId as number, motivo));
      this.aviso.set(`Cruce de la liquidación ${linea.numeroLiquidacion ?? linea.liquidacionId} rechazado.`);
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.trabajando.set(true);
    try {
      await accion();
      this.error.set(null);
      await this.cargar();
    } catch (error) {
      this.error.set(mensajeDeError(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      this.vista.set(await firstValueFrom(this.api.vista(this.corte())));
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }
}
