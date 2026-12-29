import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, effect, inject, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { CortesConocidos } from '../../core/marco/cortes-conocidos';
import { AVISO_SIN_FECHAS_DE_LOS_VALES, fechasDeLosVales, nombreDelCorte } from '../../shared/formato/formatos';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { PorcentajePipe } from '../../shared/formato/porcentaje-pipe';
import { ListaDeTareas, Tarea } from '../../shared/lista-de-tareas/lista-de-tareas';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import {
  Banco,
  CausaDelSemaforo,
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

/**
 * La semana elegida, en la dirección (UXD-24; UX-04 UXT-03): `?semana=AAAA-MM-DD`, o `?reciente=si` tras «Ver la semana
 * más reciente». Así «Atrás» desde un corte vuelve a la misma semana.
 */
const SEMANA_EN_LA_DIRECCION = {
  dia: { tipo: 'patron', parametro: 'semana', patron: /^\d{4}-\d{2}-\d{2}$/ },
  reciente: { tipo: 'patron', parametro: 'reciente', patron: /^si$/ },
} as const satisfies EsquemaDeLista;

/** `AAAA-MM-DD` como fecha local; nula si no es un día que exista. */
function deFechaDeLaApi(texto: string | null): Date | null {
  if (!texto) {
    return null;
  }
  const [anio, mes, dia] = texto.split('-').map(Number);
  const fecha = new Date(anio, mes - 1, dia);
  return fecha.getFullYear() === anio && fecha.getMonth() === mes - 1 && fecha.getDate() === dia ? fecha : null;
}

/** Por qué el semáforo de un liquidador no está en verde, junto a su estado (F16 del cierre; AP-536). */
const CAUSA_DEL_SEMAFORO: Record<CausaDelSemaforo, string> = {
  CORRIDA_FALLIDA: 'La última corrida falló',
  NO_CUADRA: 'La última corrida no cuadra',
  SIN_CORRIDA: 'Aún no tiene una corrida completada',
  CON_ERRORES: 'Quedan errores abiertos',
};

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
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly cortes = inject(CortesConocidos);

  /** El día de la semana que se consulta; al abrir, hoy en el huso del navegador. */
  protected readonly semana = new FormControl<Date | null>(new Date());
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly tablero = signal<TableroDeLaApi | null>(null);
  protected readonly cargando = signal(false);
  protected readonly fallo = signal(false);
  /** Sin día: el corte más reciente de cada liquidador, tras «Ver la semana más reciente». */
  protected readonly masReciente = signal(false);
  /** Las fechas de los vales del corte de cada tarjeta, tal como constan en los archivos (AP-442, AP-444). */
  protected readonly fechasDeLosVales = fechasDeLosVales;
  protected readonly avisoSinFechas = AVISO_SIN_FECHAS_DE_LOS_VALES;
  /** El trabajo pendiente como tareas, en el orden del servidor, con su cantidad tal como llega. */
  protected readonly tareas = computed<Tarea[]>(() =>
    (this.tablero()?.trabajoPendiente ?? []).map((pendiente) => {
      // Las fechas del corte y no su número interno (UXA-28); mientras llegan, solo el liquidador
      const corte = this.cortes.delCorte(pendiente.corteId);
      const contexto = corte
        ? `${this.nombreDelBanco(pendiente.bancoId)} · ${nombreDelCorte(corte).toLowerCase()}`
        : this.nombreDelBanco(pendiente.bancoId);
      if (pendiente.tipo === 'LIQUIDACIONES_POR_DECIDIR') {
        return {
          icono: 'interrogacion',
          tono: 'advertencia',
          textoDelTono: 'Por decidir',
          titulo: `${pendiente.cantidad} ${pendiente.cantidad === 1 ? 'liquidación por decidir' : 'liquidaciones por decidir'}`,
          contexto,
          importe: null,
          accion: { texto: 'Ir al estado de cuenta', ruta: ['/cortes', pendiente.corteId, 'estado-cuenta'] },
        };
      }
      if (pendiente.tipo === 'LIQUIDACIONES_SIN_PAGO') {
        return {
          icono: 'exclamacion',
          tono: 'peligro',
          textoDelTono: 'Falta el pago',
          titulo: `${pendiente.cantidad} ${pendiente.cantidad === 1 ? 'liquidación sin su pago' : 'liquidaciones sin su pago'}`,
          contexto,
          importe: null,
          accion: { texto: 'Ver qué hacer', ruta: ['/cortes', pendiente.corteId, 'estado-cuenta'] },
        };
      }
      if (pendiente.tipo === 'ERRORES') {
        return {
          icono: 'exclamacion',
          tono: 'peligro',
          textoDelTono: 'Por corregir',
          titulo: `${pendiente.cantidad} ${pendiente.cantidad === 1 ? 'error por corregir' : 'errores por corregir'}`,
          contexto,
          importe: null,
          accion: { texto: 'Ir a la bandeja', ruta: ['/cortes', pendiente.corteId, 'errores'] },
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
          accion: { texto: 'Revisar los cruces', ruta: ['/cortes', pendiente.corteId, 'cruces'] },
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
  protected readonly causaDelSemaforo = CAUSA_DEL_SEMAFORO;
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
      this.guardarLaSemana();
      void this.cargar();
    });
    // Las fechas de los cortes de las tareas, una vez por corte
    effect(() => {
      for (const pendiente of this.tablero()?.trabajoPendiente ?? []) {
        this.cortes.pedir(String(pendiente.corteId));
      }
    });
  }

  async ngOnInit(): Promise<void> {
    const enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, SEMANA_EN_LA_DIRECCION);
    const dia = deFechaDeLaApi(enLaDireccion.dia);
    if (enLaDireccion.reciente) {
      this.masReciente.set(true);
    } else if (dia) {
      this.semana.setValue(dia, { emitEvent: false });
    }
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
    this.guardarLaSemana();
    await this.cargar();
  }

  /** La semana elegida a la dirección, para volver a ella con «Atrás» (UXD-24). */
  private guardarLaSemana(): void {
    const estado = this.masReciente()
      ? { dia: null, reciente: 'si' }
      : { dia: this.semana.value ? aFechaDeLaApi(this.semana.value) : null, reciente: null };
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: escribirLista(estado, SEMANA_EN_LA_DIRECCION),
      queryParamsHandling: 'merge',
    });
  }
}
