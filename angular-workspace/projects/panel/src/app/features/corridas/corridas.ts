import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Corrida, CorteDeBanco } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { mensajeDeError } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { ResultadoDeCorrida } from './resultado-de-corrida';

/** Cada cuánto se mira el avance: 2 s con la pestaña visible y 10 s oculta (contrato, OPA-015). */
const SONDEO_VISIBLE_MS = 2_000;
const SONDEO_OCULTO_MS = 10_000;

/** Los cortes de un banco, lanzar su corrida y ver su avance y su resultado (HU-019, HU-024, HU-026). */
@Component({
  selector: 'conc-corridas',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
    MatProgressBarModule,
    ResultadoDeCorrida,
  ],
  templateUrl: './corridas.html',
})
export class Corridas implements OnInit {
  private readonly bancosApi = inject(BancosApi);
  private readonly cortesApi = inject(CortesApi);
  private readonly corridasApi = inject(CorridasApi);
  private readonly sesion = inject(Sesion);
  private sondeo: ReturnType<typeof setTimeout> | null = null;

  protected readonly banco = new FormControl<number | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly cortes = signal<CorteDeBanco[]>([]);
  protected readonly corrida = signal<Corrida | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly puedeOperar = signal(false);

  constructor() {
    inject(DestroyRef).onDestroy(() => this.detenerSondeo());
    this.banco.valueChanges.subscribe(() => void this.cargarCortes());
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      const bancos = await firstValueFrom(this.bancosApi.todos());
      this.bancos.set(bancos);
      this.banco.setValue(bancos.find((banco) => banco.codigo === 'diners')?.id ?? bancos[0]?.id ?? null);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  protected async cargarCortes(): Promise<void> {
    const banco = this.banco.value;
    if (banco === null) {
      return;
    }
    try {
      this.cortes.set(await firstValueFrom(this.cortesApi.delBanco(banco)));
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  protected sePuedeConciliar(corte: CorteDeBanco): boolean {
    return (
      this.puedeOperar() &&
      corte.estado === 'ABIERTO' &&
      corte.insumosPorConciliar > 0 &&
      corte.ultimaCorridaEstado !== 'EN_EJECUCION'
    );
  }

  protected async conciliar(corte: CorteDeBanco): Promise<void> {
    const banco = this.banco.value;
    if (banco === null) {
      return;
    }
    this.error.set(null);
    try {
      const lanzada = await firstValueFrom(this.corridasApi.lanzar(banco, corte.corteId));
      await this.ver(lanzada.corridaId);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  protected async ver(corridaId: number): Promise<void> {
    this.detenerSondeo();
    try {
      const corrida = await firstValueFrom(this.corridasApi.corrida(corridaId));
      this.corrida.set(corrida);
      if (corrida.estado === 'EN_EJECUCION') {
        const espera = document.hidden ? SONDEO_OCULTO_MS : SONDEO_VISIBLE_MS;
        this.sondeo = setTimeout(() => void this.ver(corridaId), espera);
      } else {
        await this.cargarCortes();
      }
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  private detenerSondeo(): void {
    if (this.sondeo !== null) {
      clearTimeout(this.sondeo);
      this.sondeo = null;
    }
  }
}
