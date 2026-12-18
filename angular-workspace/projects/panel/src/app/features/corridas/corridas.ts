import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { FormControl } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Corrida, CorteDeBanco } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { diagnosticoDe } from '../../core/http/problema';
import { pantallaDeUnCorte } from '../../core/marco/navegacion';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { ResultadoDeCorrida } from './resultado-de-corrida';

/** Cada cuánto se mira el avance: 2 s con la pestaña visible y 10 s oculta (contrato, OPA-015). */
const SONDEO_VISIBLE_MS = 2_000;
const SONDEO_OCULTO_MS = 10_000;

const VERBOS: Record<string, string> = {
  PREPARACION: 'Preparando',
  CONCILIACION: 'Conciliando',
  REPROCESO_ERRORES: 'Reprocesando los errores de',
};

/**
 * Los cortes de un banco, preparar los que tienen archivos validados y ver el avance y el resultado de su corrida
 * (HU-019, HU-024, HU-026). La conciliación con AX se lanza desde el corte, donde se ven sus tres etapas (AP-293).
 */
@Component({
  selector: 'conc-corridas',
  imports: [
    TarjetaDeDiagnostico,
    AccionesDeFila,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    MatButtonModule,
    MatProgressBarModule,
    ResultadoDeCorrida,
    ChipsDeFiltro,
    Encabezado,
    Icono,
    RouterLink,
  ],
  templateUrl: './corridas.html',
  styles: `
    conc-chips-de-filtro {
      display: block;
      margin-bottom: 16px;
    }
    .cabecera-cortes {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      gap: 4px 16px;
    }
    .subtitulo {
      margin: 0;
      font-size: 0.8125rem;
      line-height: 1.125rem;
    }
    .periodo {
      font-weight: 500;
    }
    .en-curso {
      display: flex;
      flex-direction: column;
      gap: 12px;
      padding: 16px 20px;
    }
    .cabecera-en-curso {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
    }
    .cabecera-en-curso .numero-de-corrida {
      margin: 0;
    }
    .cabecera-en-curso .titulo-seccion {
      font-size: 0.875rem;
      line-height: 1.25rem;
    }
    .numero-de-corrida {
      display: block;
      margin-top: 2px;
      font-size: 0.8125rem;
      line-height: 1.125rem;
    }
    .motivo {
      font-size: 0.8125rem;
      line-height: 1.125rem;
      color: var(--conc-texto-secundario);
    }
    .nota {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      margin: 0 0 16px;
      padding: 10px 12px;
      border-radius: var(--conc-radio-control);
      background: var(--conc-informacion-contenedor);
      color: var(--conc-informacion);
    }
    .nota conc-icono {
      margin-top: 1px;
    }
    .nota a {
      color: inherit;
      font-weight: 500;
    }
  `,
})
export class Corridas implements OnInit {
  private readonly bancosApi = inject(BancosApi);
  private readonly cortesApi = inject(CortesApi);
  private readonly corridasApi = inject(CorridasApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private sondeo: ReturnType<typeof setTimeout> | null = null;

  /** La pantalla de un corte que se pidió en el menú sin corte: el parámetro `para` de la dirección (AP-319). */
  readonly para = input<string | undefined>();
  /** Esa pantalla, si la clave es una de ellas: se avisa de que falta el corte, y el corte que se elija la abre. */
  protected readonly pantallaPedida = computed(() => pantallaDeUnCorte(this.para()));
  /** Si ya llegaron los cortes del liquidador: hasta entonces no se puede decir si hay alguno. */
  protected readonly cortesCargados = signal(false);
  protected readonly banco = new FormControl<number | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly cortes = signal<CorteDeBanco[]>([]);
  protected readonly corrida = signal<Corrida | null>(null);
  /** El corte de la corrida que se ve: el de la fila desde la que se preparó o se pidió su resultado. */
  protected readonly corteDeLaCorrida = signal<CorteDeBanco | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  /** El liquidador elegido, como señal, para el título de la tabla. */
  private readonly bancoElegido = signal<number | null>(null);
  protected readonly opcionesDeBanco = computed<OpcionDeFiltro[]>(() =>
    this.bancos().map((banco) => ({ valor: String(banco.id), texto: banco.nombre })),
  );
  protected readonly nombreDelBanco = computed(
    () => this.bancos().find((banco) => banco.id === this.bancoElegido())?.nombre ?? 'el liquidador',
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.detenerSondeo());
    this.banco.valueChanges.subscribe((banco) => {
      this.bancoElegido.set(banco);
      void this.cargarCortes();
    });
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      const bancos = await firstValueFrom(this.bancosApi.todos());
      this.bancos.set(bancos);
      this.banco.setValue(bancos.find((banco) => banco.codigo === 'diners')?.id ?? bancos[0]?.id ?? null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected async cargarCortes(): Promise<void> {
    const banco = this.banco.value;
    if (banco === null) {
      return;
    }
    try {
      this.cortes.set(await firstValueFrom(this.cortesApi.delBanco(banco)));
      this.cortesCargados.set(true);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** Adónde lleva el periodo de un corte: la pantalla pedida en el menú, si se pidió una; si no, el corte (AP-319). */
  protected destinoDelCorte(corte: CorteDeBanco): string {
    return this.pantallaPedida()?.delCorte(corte.corteId) ?? `/cortes/${corte.corteId}`;
  }

  /** Adónde se puede ir desde cada corte (CUI-09): en un menú si son más de dos. */
  protected acciones(corte: CorteDeBanco): AccionDeFila[] {
    const acciones: AccionDeFila[] = [
      { texto: 'Ver corte', ejecutar: () => void this.router.navigate(['/cortes', corte.corteId]) },
    ];
    const ultima = corte.ultimaCorridaId;
    if (ultima !== null) {
      acciones.push(
        { texto: 'Ver resultado', ejecutar: () => void this.ver(ultima, corte) },
        { texto: 'Ver errores', ejecutar: () => void this.router.navigate(['/cortes', corte.corteId, 'errores']) },
      );
      if (this.puedeOperar()) {
        acciones.push({
          texto: 'Archivo para el ERP',
          ejecutar: () => void this.router.navigate(['/cortes', corte.corteId, 'erp']),
        });
      }
    }
    return acciones;
  }

  /** Lo que hace la corrida en curso, para el título de su tarjeta. */
  protected verboDe(tipo: string): string {
    return VERBOS[tipo] ?? 'Procesando';
  }

  protected elegirBanco(valor: string): void {
    this.banco.setValue(Number(valor));
  }

  /**
   * Preparar es la etapa 1 (AP-293): hay archivos validados del corte que esperan su preparación. Si no se puede, el
   * botón queda deshabilitado y dice por qué (rediseño, plan §7).
   */
  protected motivoParaNoPreparar(corte: CorteDeBanco): string | null {
    if (corte.ultimaCorridaEstado === 'EN_EJECUCION') {
      return 'Hay una corrida en curso';
    }
    if (corte.insumosPorConciliar === 0) {
      return 'Sin archivos nuevos que preparar';
    }
    return null;
  }

  protected async preparar(corte: CorteDeBanco): Promise<void> {
    const banco = this.banco.value;
    if (banco === null || !this.puedeOperar() || corte.estado !== 'ABIERTO' || this.motivoParaNoPreparar(corte) !== null) {
      return;
    }
    this.error.set(null);
    try {
      const lanzada = await firstValueFrom(this.corridasApi.lanzar(banco, corte.corteId, 'PREPARAR'));
      await this.ver(lanzada.corridaId, corte);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected async ver(corridaId: number, corte: CorteDeBanco | null = this.corteDeLaCorrida()): Promise<void> {
    this.detenerSondeo();
    this.corteDeLaCorrida.set(corte);
    try {
      const corrida = await firstValueFrom(this.corridasApi.corrida(corridaId));
      this.corrida.set(corrida);
      if (corrida.estado === 'EN_EJECUCION') {
        const espera = document.hidden ? SONDEO_OCULTO_MS : SONDEO_VISIBLE_MS;
        this.sondeo = setTimeout(() => void this.ver(corridaId, corte), espera);
      } else {
        await this.cargarCortes();
      }
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  private detenerSondeo(): void {
    if (this.sondeo !== null) {
      clearTimeout(this.sondeo);
      this.sondeo = null;
    }
  }
}
