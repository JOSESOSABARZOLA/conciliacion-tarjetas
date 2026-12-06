import { Cargando } from '../../shared/cargando/cargando';
import { Icono } from '../../shared/icono/icono';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Corrida, CorridaResumen, CorteDetalle, Progreso } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { ExportablesApi } from '../../core/api/exportables-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { BalanceDeLaCorrida } from './balance-de-la-corrida';
import { TransaccionesDelCorte } from './transacciones-del-corte';

/** Cada cuánto se pregunta el avance: 2 s, y 10 s con la pestaña oculta (DOC-015 §5.6.2). */
const SONDEO_MS = 2000;
const SONDEO_OCULTA_MS = 10000;

/** Un paso de la lista para cerrar el corte, leído de `checklistCierre`. */
interface PasoDelCierre {
  texto: string;
  listo: boolean;
  detalle: string;
}

/**
 * SCR-006: un corte con sus liquidaciones, lo que falta para cerrarlo, su historial de corridas, el avance de la que
 * está en curso y el detalle voucher a voucher (HU-024, HU-026).
 */
@Component({
  selector: 'conc-corte',
  imports: [
    BalanceDeLaCorrida,
    Icono,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaHoraPipe,
    FechaPipe,
    RouterLink,
    MatButtonModule,
    MatProgressBarModule,
    TransaccionesDelCorte,
  ],
  templateUrl: './corte.html',
  styleUrl: './corte.scss',
})
export class Corte implements OnInit {
  readonly corteId = input.required<string>();

  private readonly cortes = inject(CortesApi);
  private readonly corridas = inject(CorridasApi);
  private readonly exportables = inject(ExportablesApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);
  private sondeo: ReturnType<typeof setTimeout> | null = null;

  protected readonly corte = signal<CorteDetalle | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly lanzando = signal(false);
  protected readonly puedeOperar = signal(false);
  protected readonly enEjecucion = computed(() =>
    (this.corte()?.corridas ?? []).some((corrida) => corrida.estado === 'EN_EJECUCION'),
  );
  /** El avance de la corrida en curso, o el de la última si falló. */
  protected readonly progreso = signal<Progreso | null>(null);
  protected readonly sinConexion = signal(false);
  /** Sube cuando termina una corrida, para que el detalle voucher a voucher se vuelva a pedir. */
  protected readonly version = signal(0);
  protected readonly ultimaCompletada = computed(() =>
    (this.corte()?.corridas ?? []).find((corrida) => corrida.estado === 'COMPLETADA'),
  );
  protected readonly rutaDelResumen = (corridaId: number): string => this.corridas.rutaDelResumen(corridaId);
  /** El reporte para el liquidador del corte (OPA-083; AP-276): solo para quien opera (D-T2). */
  protected readonly rutaDelReporteParaElBanco = (corteId: number): string =>
    this.exportables.rutaDelReporteParaElBanco(corteId);
  /** La última corrida completada con sus términos en importe, para el balance (AP-240). */
  protected readonly balance = signal<Corrida | null>(null);
  protected readonly pasosDelCierre = computed<PasoDelCierre[]>(() => {
    const lista = this.corte()?.checklistCierre;
    if (!lista) {
      return [];
    }
    const { erroresAbiertos, debilesPendientes, sobrantesSinExportar, exportacionesContabilizadas, transitoriaCero } =
      lista;
    return [
      {
        texto: 'Errores abiertos',
        listo: erroresAbiertos === 0,
        detalle: erroresAbiertos === 0 ? 'Ninguno' : `${erroresAbiertos} por resolver`,
      },
      {
        texto: 'Cruces débiles por confirmar',
        listo: debilesPendientes === 0,
        detalle: debilesPendientes === 0 ? 'Ninguno' : `${debilesPendientes} por confirmar`,
      },
      {
        texto: 'Sobrantes sin exportar',
        listo: sobrantesSinExportar === 0,
        detalle: sobrantesSinExportar === 0 ? 'Ninguno' : `${sobrantesSinExportar} por exportar`,
      },
      {
        texto: 'Exportaciones contabilizadas',
        listo: exportacionesContabilizadas,
        detalle: exportacionesContabilizadas ? 'Sí' : 'Aún no',
      },
      {
        texto: 'Cuenta transitoria en cero',
        listo: transitoriaCero === true,
        detalle: transitoriaCero === null ? 'Sin calcular' : transitoriaCero ? 'Sí' : 'No',
      },
    ];
  });
  protected readonly pasosListos = computed(() => this.pasosDelCierre().filter((paso) => paso.listo).length);

  constructor() {
    inject(DestroyRef).onDestroy(() => this.detenerSondeo());
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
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

  protected marcas(bancoId: number): string[] {
    return this.bancos().find((banco) => banco.id === bancoId)?.marcas ?? [];
  }

  protected async cargar(): Promise<void> {
    try {
      const corte = await firstValueFrom(this.cortes.detalle(Number(this.corteId())));
      this.corte.set(corte);
      this.error.set(null);
      void this.leerElBalance(corte);
      await this.seguirLaUltima(corte.corridas[0]);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** El balance es el de la última corrida completada; sin ninguna, no se muestra. */
  private async leerElBalance(corte: CorteDetalle): Promise<void> {
    const completada = corte.corridas.find((corrida) => corrida.estado === 'COMPLETADA');
    if (!completada) {
      this.balance.set(null);
      return;
    }
    try {
      this.balance.set(await firstValueFrom(this.corridas.corrida(completada.id)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** La más reciente va primero: si está en curso se sigue su avance; si falló, se dice en qué paso y por qué. */
  private async seguirLaUltima(ultima: CorridaResumen | undefined): Promise<void> {
    this.detenerSondeo();
    if (ultima?.estado === 'EN_EJECUCION') {
      await this.preguntarAvance(ultima.id);
    } else if (ultima?.estado === 'FALLIDA') {
      this.progreso.set(await firstValueFrom(this.corridas.progreso(ultima.id)));
    } else {
      this.progreso.set(null);
    }
  }

  private async preguntarAvance(corridaId: number): Promise<void> {
    try {
      const avance = await firstValueFrom(this.corridas.progreso(corridaId));
      this.sinConexion.set(false);
      if (avance.estado !== 'EN_EJECUCION') {
        this.progreso.set(null);
        this.version.update((version) => version + 1);
        await this.cargar();
        return;
      }
      this.progreso.set(avance);
    } catch {
      this.sinConexion.set(true);
    }
    const espera = document.visibilityState === 'hidden' ? SONDEO_OCULTA_MS : SONDEO_MS;
    this.sondeo = setTimeout(() => void this.preguntarAvance(corridaId), espera);
  }

  private detenerSondeo(): void {
    if (this.sondeo !== null) {
      clearTimeout(this.sondeo);
      this.sondeo = null;
    }
  }

  protected faltan(segundos: number | null): string {
    if (segundos === null) {
      return 'calculando el tiempo que falta';
    }
    return segundos < 60 ? `faltan unos ${segundos} s` : `faltan unos ${Math.ceil(segundos / 60)} min`;
  }

  protected async conciliar(corte: CorteDetalle): Promise<void> {
    this.lanzando.set(true);
    try {
      await firstValueFrom(this.corridas.lanzar(corte.bancoId, corte.corteId));
      await this.cargar();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.lanzando.set(false);
    }
  }
}
