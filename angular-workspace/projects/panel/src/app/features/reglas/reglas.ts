import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Copiable } from '../../shared/copiable/copiable';
import { ValorLegible } from '../../shared/valor-legible/valor-legible';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, DiferenciaDeReglas, ReglasDelLiquidador, VersionDeReglas } from '../../core/api/contrato';
import { ReglasApi } from '../../core/api/reglas-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';

/** El valor de la ruta para el pack común, que no tiene banco. */
export const PACK_COMUN = 'comun';

/** El título legible de cada archivo del pack (CUI-20). */
const TITULO_DEL_ARCHIVO: Record<string, string> = {
  'bank.yaml': 'Liquidador, calendario y plazos',
  'matching.yaml': 'Llaves de cruce y tolerancias',
  'calculos.yaml': 'Cálculos',
  'contabilizacion.yaml': 'Archivo al ERP y contabilización',
  'common.yaml': 'Pack común',
  'campos-canonicos.yaml': 'Campos canónicos',
  'feriados-ecuador.yaml': 'Feriados',
};

/**
 * SCR-018: las reglas por liquidador (HU-060; AP-231). Solo lectura: la versión vigente y su configuración registrada,
 * por archivo del pack; los parámetros efectivos, y el historial de versiones con sus diferencias. Los valores se
 * muestran tal como están en el pack.
 */
@Component({
  selector: 'conc-reglas',
  imports: [
    TarjetaDeDiagnostico,
    EstadoVacio,
    FechaHoraPipe,
    Copiable,
    ValorLegible,
    MatButtonModule,
    ChipsDeFiltro,
    Encabezado,
    Icono,
  ],
  templateUrl: './reglas.html',
  styles: `
    .liquidadores {
      display: block;
      margin-bottom: 16px;
    }
    h3 {
      margin: 20px 0 8px;
      font-size: 0.875rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    details {
      border-top: 1px solid var(--conc-separador);
      padding: 8px 0;
    }
    summary {
      cursor: pointer;
      font-weight: 600;
    }
    summary .huella {
      font-weight: 400;
      color: var(--conc-texto-secundario);
    }
    .contenido-del-archivo {
      margin: 8px 0 0;
      padding: 12px;
      border-radius: var(--conc-radio-control);
      background: var(--conc-fondo);
    }
  `,
})
export class Reglas {
  private readonly api = inject(ReglasApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly router = inject(Router);

  /** El liquidador de la ruta {@code bank-packs/:bancoId}, o {@code comun}; vacío sin elegir. */
  readonly bancoId = input<string | undefined>();

  protected readonly comun = PACK_COMUN;
  protected readonly elegido = computed(() => this.bancoId() ?? null);
  protected readonly bancos = signal<Banco[]>([]);
  /** Los liquidadores y el pack común, como botones (rediseño, plan §7). */
  protected readonly opcionesDeLiquidador = computed<OpcionDeFiltro[]>(() => [
    ...this.bancos().map((banco) => ({ valor: String(banco.id), texto: banco.nombre })),
    { valor: PACK_COMUN, texto: 'Pack común' },
  ]);
  protected readonly versiones = signal<VersionDeReglas[]>([]);
  protected readonly reglas = signal<ReglasDelLiquidador | null>(null);
  protected readonly diferencias = signal<{ contra: VersionDeReglas; cambios: DiferenciaDeReglas[] } | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly archivos = computed(() =>
    Object.entries(this.reglas()?.config.archivos ?? {}).map(([ruta, contenido]) => ({
      ruta,
      titulo: titulo(ruta),
      contenido,
    })),
  );

  constructor() {
    void this.cargarBancos();
    effect(() => {
      const elegido = this.elegido();
      untracked(() => void this.cargar(elegido));
    });
  }

  protected async elegir(valor: string): Promise<void> {
    await this.router.navigate(['/bank-packs', valor]);
  }

  protected async ver(version: VersionDeReglas): Promise<void> {
    await this.hacer(async () => {
      this.reglas.set(await firstValueFrom(this.api.reglas(version.id)));
      this.diferencias.set(null);
    });
  }

  /** Qué cambió desde {@code contra} hasta la versión que se está viendo. */
  protected async compararCon(contra: VersionDeReglas): Promise<void> {
    const actual = this.reglas();
    if (!actual) {
      return;
    }
    await this.hacer(async () => {
      this.diferencias.set({ contra, cambios: await firstValueFrom(this.api.diferencias(actual.id, contra.id)) });
    });
  }

  private async cargarBancos(): Promise<void> {
    try {
      this.bancos.set((await firstValueFrom(this.bancosApi.todos())).filter((banco) => banco.esAdquirente));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  private async cargar(elegido: string | null): Promise<void> {
    this.reglas.set(null);
    this.diferencias.set(null);
    this.versiones.set([]);
    if (elegido === null) {
      return;
    }
    await this.hacer(async () => {
      const todas =
        elegido === PACK_COMUN
          ? (await firstValueFrom(this.api.versiones(null))).filter((version) => version.ambito === 'COMUN')
          : await firstValueFrom(this.api.versiones(Number(elegido)));
      this.versiones.set(todas);
      const vigente = todas.find((version) => version.vigente) ?? todas[0];
      if (vigente) {
        this.reglas.set(await firstValueFrom(this.api.reglas(vigente.id)));
      }
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    try {
      await accion();
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}

function titulo(ruta: string): string {
  if (ruta.startsWith('layouts/')) {
    return `Formato del archivo: ${ruta.slice('layouts/'.length).replace(/\.yaml$/, '')}`;
  }
  return TITULO_DEL_ARCHIVO[ruta] ?? ruta;
}
