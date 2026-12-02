import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Tablero as TableroDeLaApi } from '../../core/api/contrato';
import { TableroApi } from '../../core/api/tablero-api';

const NOMBRE_DEL_PENDIENTE: Record<string, string> = {
  ERRORES: 'Errores por corregir',
  DEBILES: 'Cruces débiles por confirmar',
};

/** Hoy en el huso del navegador, como AAAA-MM-DD: el día que elige el selector de semana al abrir. */
function hoy(): string {
  const ahora = new Date();
  const mes = String(ahora.getMonth() + 1).padStart(2, '0');
  const dia = String(ahora.getDate()).padStart(2, '0');
  return `${ahora.getFullYear()}-${mes}-${dia}`;
}

/** SCR-002: una tarjeta por liquidador con el corte de la semana, y el trabajo pendiente (HU-050). */
@Component({
  selector: 'conc-tablero',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    EtiquetaDeEstado,
    EstadoVacio,
    Cargando,
    TarjetaDeDiagnostico,
    FechaPipe,
  ],
  templateUrl: './tablero.html',
  styleUrl: './tablero.scss',
})
export class Tablero implements OnInit {
  private readonly tableroApi = inject(TableroApi);
  private readonly bancosApi = inject(BancosApi);

  protected readonly semana = new FormControl<string>(hoy(), { nonNullable: true });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly tablero = signal<TableroDeLaApi | null>(null);
  protected readonly cargando = signal(false);
  protected readonly fallo = signal(false);
  /** Sin día: el corte más reciente de cada liquidador, tras «Limpiar filtros». */
  protected readonly masReciente = signal(false);
  protected readonly nombreDelPendiente = NOMBRE_DEL_PENDIENTE;
  protected readonly sinTarjetas = computed(() => this.tablero()?.tarjetas.length === 0);
  /** Si falla, se conservan los últimos datos buenos (SCR-002 §5.7). */
  protected readonly diagnosticoDelFallo = computed<Diagnostico>(() => ({
    quePaso: 'No se pudo actualizar el estado.',
    porQue: null,
    queHacer: this.tablero() ? 'Se muestran los últimos datos obtenidos. Reintente en un momento.' : 'Reintente en un momento.',
    detalles: [],
  }));

  constructor() {
    this.semana.valueChanges.subscribe(() => {
      this.masReciente.set(false);
      void this.cargar();
    });
  }

  async ngOnInit(): Promise<void> {
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch {
      this.fallo.set(true);
    }
    await this.cargar();
  }

  protected nombreDelBanco(bancoId: number): string {
    return this.bancos().find((banco) => banco.id === bancoId)?.nombre ?? `Liquidador ${bancoId}`;
  }

  /** Conserva el último estado bueno si la consulta falla (SCR-002 §5.7). */
  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const dia = this.masReciente() ? null : this.semana.value;
      this.tablero.set(await firstValueFrom(this.tableroApi.deLaSemana(dia)));
      this.fallo.set(false);
    } catch {
      this.fallo.set(true);
    } finally {
      this.cargando.set(false);
    }
  }

  protected async verMasRecientes(): Promise<void> {
    this.masReciente.set(true);
    await this.cargar();
  }
}
