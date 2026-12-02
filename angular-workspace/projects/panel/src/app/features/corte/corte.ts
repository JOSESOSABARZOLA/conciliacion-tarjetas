import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, CorridaResumen, CorteDetalle } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { mensajeDeError } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';

/** SCR-006: un corte con sus liquidaciones, lo que falta para cerrarlo y su historial de corridas (HU-024, HU-026). */
@Component({
  selector: 'conc-corte',
  imports: [RouterLink, MatButtonModule],
  templateUrl: './corte.html',
})
export class Corte implements OnInit {
  readonly corteId = input.required<string>();

  private readonly cortes = inject(CortesApi);
  private readonly corridas = inject(CorridasApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);

  protected readonly corte = signal<CorteDetalle | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly lanzando = signal(false);
  protected readonly puedeOperar = signal(false);
  protected readonly enEjecucion = computed(() =>
    (this.corte()?.corridas ?? []).some((corrida) => corrida.estado === 'EN_EJECUCION'),
  );

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
    await this.cargar();
  }

  protected liquidador(bancoId: number): string {
    return this.bancos().find((banco) => banco.id === bancoId)?.nombre ?? `Liquidador ${bancoId}`;
  }

  protected tipo(corrida: CorridaResumen): string {
    return corrida.tipo === 'CONCILIACION' ? 'Total' : 'Reproceso';
  }

  protected resultado(corrida: CorridaResumen): string {
    if (corrida.cuadra === null) {
      return '—';
    }
    const cruce = corrida.pctCruce === null ? '' : ` · ${corrida.pctCruce} % de cruce`;
    return (corrida.cuadra ? 'Cuadra' : 'No cuadra') + cruce;
  }

  protected async cargar(): Promise<void> {
    try {
      this.corte.set(await firstValueFrom(this.cortes.detalle(Number(this.corteId()))));
      this.error.set(null);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  protected async conciliar(corte: CorteDetalle): Promise<void> {
    this.lanzando.set(true);
    try {
      await firstValueFrom(this.corridas.lanzar(corte.bancoId, corte.corteId));
      await this.cargar();
    } catch (error) {
      this.error.set(mensajeDeError(error));
    } finally {
      this.lanzando.set(false);
    }
  }
}
