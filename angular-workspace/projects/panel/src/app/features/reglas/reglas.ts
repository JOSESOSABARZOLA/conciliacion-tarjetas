import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Copiable } from '../../shared/copiable/copiable';
import { ValorLegible } from '../../shared/valor-legible/valor-legible';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { ActivatedRoute, Router } from '@angular/router';
import { BreakpointObserver } from '@angular/cdk/layout';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';
import { Cargando } from '../../shared/cargando/cargando';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, DiferenciaDeReglas, ReglasDelLiquidador, VersionDeReglas } from '../../core/api/contrato';
import { ReglasApi } from '../../core/api/reglas-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Alerta } from '../../shared/alerta/alerta';

/** El valor de la ruta para el pack común, que no tiene banco. */
export const PACK_COMUN = 'comun';

/** La versión vista y la comparada, en la dirección (UXD-24; UXV-12). Lo que no se reconoce se ignora (DEC-014). */
const LISTA_EN_LA_DIRECCION = {
  version: { tipo: 'patron', parametro: 'version', patron: /^\d{1,9}$/ },
  contra: { tipo: 'patron', parametro: 'contra', patron: /^\d{1,9}$/ },
} as const satisfies EsquemaDeLista;

/** El tipo de cambio en palabras (UXS-16). */
const CAMBIO_EN_PALABRAS: Record<DiferenciaDeReglas['cambio'], string> = {
  AGREGADO: 'Añadido',
  QUITADO: 'Quitado',
  CAMBIADO: 'Cambiado',
};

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
    Alerta,
    TarjetaDeDiagnostico,
    EstadoVacio,
    FechaHoraPipe,
    Copiable,
    ValorLegible,
    MatButtonModule,
    ChipsDeFiltro,
    Encabezado,
    Cargando,
  ],
  templateUrl: './reglas.html',
  styles: `
    .liquidadores {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    h3 {
      margin: var(--conc-espacio-5) 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    details {
      border-top: 1px solid var(--conc-separador);
      padding: var(--conc-espacio-2) 0;
    }
    summary {
      cursor: pointer;
      font-weight: var(--conc-peso-semi);
    }
    summary .huella {
      font-weight: var(--conc-peso-normal);
      color: var(--conc-texto-secundario);
    }
    .cambios {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .cambios > li {
      padding: var(--conc-espacio-3) 0;
      border-top: 1px solid var(--conc-separador);
    }
    .cambios dl {
      display: grid;
      grid-template-columns: minmax(5rem, auto) 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-3);
      margin: 0;
    }
    .cambios dt {
      color: var(--conc-texto-secundario);
    }
    .cambios dd {
      margin: 0;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .contenido-del-archivo {
      margin: var(--conc-espacio-2) 0 0;
      padding: var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
      background: var(--conc-fondo);
    }
  `,
})
export class Reglas {
  private readonly api = inject(ReglasApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly router = inject(Router);
  private readonly ruta = inject(ActivatedRoute);
  /** Lo que pide la dirección al abrir; se usa una vez, con el liquidador de la ruta. */
  private pedido: { version: string | null; contra: string | null } | null = leerLista(
    this.ruta.snapshot.queryParamMap,
    LISTA_EN_LA_DIRECCION,
  );
  /** Por debajo de 1024 px, cada diferencia en una columna: antes arriba y después abajo (UXS-16). */
  protected readonly estrecho = toSignal(
    inject(BreakpointObserver)
      .observe(hasta(PUNTOS_DE_CORTE.amplio))
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  protected readonly cargando = signal(false);
  protected readonly enPalabras = CAMBIO_EN_PALABRAS;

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
    this.escribirEnLaDireccion(version, null);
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
    this.escribirEnLaDireccion(actual, contra);
    await this.hacer(async () => {
      this.diferencias.set({ contra, cambios: await firstValueFrom(this.api.diferencias(actual.id, contra.id)) });
    });
  }

  /** La versión vista (si no es la vigente) y la comparada, en la dirección. */
  private escribirEnLaDireccion(vista: { id: number; vigente: boolean }, contra: VersionDeReglas | null): void {
    void this.router.navigate([], {
      relativeTo: this.ruta,
      replaceUrl: false,
      queryParams: escribirLista(
        { version: vista.vigente ? null : String(vista.id), contra: contra ? String(contra.id) : null },
        LISTA_EN_LA_DIRECCION,
      ),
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
    const pedido = this.pedido;
    this.pedido = null;
    if (elegido === null) {
      return;
    }
    this.cargando.set(true);
    await this.hacer(async () => {
      const todas =
        elegido === PACK_COMUN
          ? (await firstValueFrom(this.api.versiones(null))).filter((version) => version.ambito === 'COMUN')
          : await firstValueFrom(this.api.versiones(Number(elegido)));
      this.versiones.set(todas);
      // La de la dirección, si es de este liquidador; si no, la vigente
      const vista =
        todas.find((version) => String(version.id) === pedido?.version) ??
        todas.find((version) => version.vigente) ??
        todas[0];
      if (vista) {
        this.reglas.set(await firstValueFrom(this.api.reglas(vista.id)));
        const contra = todas.find((version) => String(version.id) === pedido?.contra && version.id !== vista.id);
        if (contra) {
          this.diferencias.set({ contra, cambios: await firstValueFrom(this.api.diferencias(vista.id, contra.id)) });
        }
      }
    });
    this.cargando.set(false);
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
