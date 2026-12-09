import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { PorcentajePipe } from '../../shared/formato/porcentaje-pipe';
import { ListaDeTareas, Tarea } from '../../shared/lista-de-tareas/lista-de-tareas';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import {
  Banco,
  EstadoDeCuentaDeLaTarjeta,
  SemaforoContraEstadoDeCuenta,
  Tablero as TableroDeLaApi,
} from '../../core/api/contrato';
import { TableroApi } from '../../core/api/tablero-api';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';

/**
 * Los colores del semáforo del estado de cuenta, del que más urge revisar al que menos (AP-286): falta el pago, decidir,
 * se paga el mes siguiente, cuadra.
 */
const PEOR_PRIMERO: { codigo: SemaforoContraEstadoDeCuenta; clave: keyof EstadoDeCuentaDeLaTarjeta['semaforo'] }[] = [
  { codigo: 'ROJO', clave: 'rojo' },
  { codigo: 'AMARILLO', clave: 'amarillo' },
  { codigo: 'GRIS', clave: 'gris' },
  { codigo: 'VERDE', clave: 'verde' },
];

const NOMBRE_DEL_PENDIENTE: Record<string, string> = {
  ERRORES: 'Errores por corregir',
  DEBILES: 'Cruces débiles por confirmar',
};

/**
 * SCR-002: lo que requiere acción y la salud del cruce de cada liquidador en la semana (HU-050; rediseño, plan §7). Sin
 * tarjetas de cifra ni importes de la semana: el contrato no los trae (C1, C2; D4 de AP-310).
 */
@Component({
  selector: 'conc-tablero',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    MatDatepickerModule,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    EtiquetaDeEstado,
    EstadoVacio,
    Cargando,
    TarjetaDeDiagnostico,
    FechaPipe,
    Encabezado,
    ListaDeTareas,
    PorcentajePipe,
  ],
  templateUrl: './tablero.html',
  styleUrl: './tablero.scss',
})
export class Tablero implements OnInit {
  private readonly tableroApi = inject(TableroApi);
  private readonly bancosApi = inject(BancosApi);

  /** El día de la semana que se consulta; al abrir, hoy en el huso del navegador. */
  protected readonly semana = new FormControl<Date | null>(new Date());
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly tablero = signal<TableroDeLaApi | null>(null);
  protected readonly cargando = signal(false);
  protected readonly fallo = signal(false);
  /** Sin día: el corte más reciente de cada liquidador, tras «Ver la semana más reciente». */
  protected readonly masReciente = signal(false);
  /** El trabajo pendiente como tareas, en el orden del servidor, con su cantidad tal como llega. */
  protected readonly tareas = computed<Tarea[]>(() =>
    (this.tablero()?.trabajoPendiente ?? []).map((pendiente) => {
      const contexto = `${this.nombreDelBanco(pendiente.bancoId)} · corte ${pendiente.corteId}`;
      if (pendiente.tipo === 'ERRORES') {
        return {
          icono: 'exclamacion',
          tono: 'peligro',
          textoDelTono: 'Por corregir',
          titulo: `${pendiente.cantidad} ${pendiente.cantidad === 1 ? 'error por corregir' : 'errores por corregir'}`,
          contexto,
          importe: null,
          accion: { texto: 'Ir a la bandeja', ruta: ['/errores', pendiente.corteId] },
        };
      }
      if (pendiente.tipo === 'DEBILES') {
        return {
          icono: 'interrogacion',
          tono: 'advertencia',
          textoDelTono: 'Por confirmar',
          titulo: `${pendiente.cantidad} ${pendiente.cantidad === 1 ? 'cruce débil por confirmar' : 'cruces débiles por confirmar'}`,
          contexto,
          importe: null,
          accion: { texto: 'Revisar los cruces', ruta: ['/cortes', pendiente.corteId, 'cruces-propuestos'] },
        };
      }
      return {
        icono: 'reloj',
        tono: 'neutro',
        textoDelTono: 'Pendiente',
        titulo: `${NOMBRE_DEL_PENDIENTE[pendiente.tipo] ?? pendiente.tipo}: ${pendiente.cantidad}`,
        contexto,
        importe: null,
        accion: { texto: 'Ver el corte', ruta: ['/cortes', pendiente.corteId] },
      };
    }),
  );
  protected readonly sinTarjetas = computed(() => this.tablero()?.tarjetas.length === 0);
  /** Si falla, se conservan los últimos datos buenos (SCR-002 §5.7). */
  protected readonly diagnosticoDelFallo = computed<Diagnostico>(() => ({
    quePaso: 'No se pudo actualizar el estado.',
    porQue: null,
    queHacer: this.tablero() ? 'Se muestran los últimos datos obtenidos. Reintente en un momento.' : 'Reintente en un momento.',
    detalles: [],
  }));

  constructor() {
    this.semana.valueChanges.subscribe((dia) => {
      if (dia === null) {
        // Vacío o una fecha que no existe: el campo lo marca y la consulta sigue con la última semana pedida
        return;
      }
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

  /** El color de la tarjeta: el de la liquidación que más urge revisar en SCR-011. */
  protected peorColor(cuenta: EstadoDeCuentaDeLaTarjeta): SemaforoContraEstadoDeCuenta {
    return PEOR_PRIMERO.find((color) => cuenta.semaforo[color.clave] > 0)?.codigo ?? 'VERDE';
  }

  protected nombreDelBanco(bancoId: number): string {
    return this.bancos().find((banco) => banco.id === bancoId)?.nombre ?? `Liquidador ${bancoId}`;
  }

  /** Conserva el último estado bueno si la consulta falla (SCR-002 §5.7). */
  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const dia = this.masReciente() || this.semana.value === null ? null : aFechaDeLaApi(this.semana.value);
      this.tablero.set(await firstValueFrom(this.tableroApi.deLaSemana(dia)));
      this.fallo.set(false);
    } catch {
      this.fallo.set(true);
    } finally {
      this.cargando.set(false);
    }
  }

  /** El día elegido como `AAAA-MM-DD`, para mostrarlo con el formato del panel. */
  protected diaElegido(): string {
    return aFechaDeLaApi(this.semana.value);
  }

  protected async verMasRecientes(): Promise<void> {
    this.masReciente.set(true);
    await this.cargar();
  }
}
