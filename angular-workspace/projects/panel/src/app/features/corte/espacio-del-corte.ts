import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatTabsModule } from '@angular/material/tabs';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { CortesConocidos } from '../../core/marco/cortes-conocidos';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { nombreDelCorte } from '../../shared/formato/formatos';
import { CorteActual } from './corte-actual';
import { ETAPAS_DEL_CORTE, pasoActual } from './etapas-del-corte';

/** Una pestaña del corte: su ruta relativa, y el contador del servidor con lo que cuenta, si lo tiene. */
interface Pestana {
  texto: string;
  ruta: string;
  exacta: boolean;
  contador: number | null;
  queCuenta: string;
}

/** Quién ve la pestaña del ERP: quien opera y el auditor, que solo consulta (AP-417, AP-425). */
const VEN_EL_ERP = [...OPERAN, 'AUDITOR'];

/**
 * UXS-06: el espacio del corte (NAV-1, NAV-2; UX-03 PL-C). Una línea con el liquidador, las fechas, el estado y la etapa,
 * las pestañas de sus pantallas con sus contadores y la pestaña abierta. En «General» la línea no se muestra: su título,
 * su estado y la franja de etapas ya lo dicen (F9 de la crítica del UX-07, AP-454). Los contadores son campos del servidor
 * (`etapas.liquidacionesPorDecidir`, `checklistCierre.debilesPendientes` y `checklistCierre.erroresAbiertos`): sin el
 * campo, no hay contador. Cada pantalla conserva su título (h1); esta línea no es un título.
 */
@Component({
  selector: 'conc-espacio-del-corte',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatTabsModule, RouterLink, RouterLinkActive, RouterOutlet, EtiquetaDeEstado],
  template: `
    <div class="espacio-del-corte">
      @if (!enGeneral()) {
        <p class="contexto-del-corte">
          @if (conocido(); as corte) {
            <strong>{{ corte.liquidador }}</strong>
            <span>{{ periodo() }}</span>
          } @else {
            <strong>Corte {{ corteId() }}</strong>
          }
          @if (actual(); as corte) {
            <conc-estado dominio="corte" [codigo]="corte.estado" />
            @if (etapa(); as paso) {
              <span>Etapa {{ paso.numero }} de {{ totalDeEtapas }}: {{ paso.titulo }}</span>
            }
          }
        </p>
      }
      <!-- Material 22 exige el panel asociado: las pestañas son una lista de pestañas con aria-selected (UXC-19) -->
      <nav mat-tab-nav-bar [tabPanel]="panel" class="pestanas" aria-label="Pantallas del corte">
        @for (pestana of pestanas(); track pestana.ruta) {
          <a
            mat-tab-link
            [routerLink]="pestana.ruta"
            routerLinkActive
            #activa="routerLinkActive"
            [routerLinkActiveOptions]="{ exact: pestana.exacta }"
            [active]="activa.isActive"
          >
            {{ pestana.texto }}
            @if (pestana.contador !== null) {
              <span class="solo-lector">, </span>
              <span class="contador" [class.contador--pendiente]="pestana.contador > 0">{{ pestana.contador }}</span>
              <span class="solo-lector"> {{ pestana.queCuenta }}</span>
            }
          </a>
        }
      </nav>
      <mat-tab-nav-panel #panel>
        <router-outlet />
      </mat-tab-nav-panel>
    </div>
  `,
  styles: `
    .contexto-del-corte {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-1) var(--conc-espacio-3);
      margin: 0 0 var(--conc-espacio-2);
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .contexto-del-corte strong {
      color: var(--conc-texto);
    }
    .pestanas {
      margin-bottom: var(--conc-espacio-5);
      border-bottom: var(--conc-borde-ancho) solid var(--conc-borde);
    }
    .contador {
      display: inline-block;
      min-width: 1.25rem;
      margin-left: var(--conc-espacio-2);
      padding: 0 6px;
      border-radius: var(--conc-radio-pildora);
      font: var(--conc-tipo-leyenda);
      font-weight: var(--conc-peso-semi);
      font-variant-numeric: tabular-nums;
      text-align: center;
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
    .contador--pendiente {
      color: var(--conc-peligro);
      background: var(--conc-peligro-contenedor);
    }
  `,
})
export class EspacioDelCorte {
  readonly corteId = input.required<string>();

  private readonly corteActual = inject(CorteActual);
  private readonly cortesConocidos = inject(CortesConocidos);
  private readonly sesion = inject(Sesion);
  protected readonly totalDeEtapas = ETAPAS_DEL_CORTE.length;
  private readonly router = inject(Router);
  /** La pestaña «General» (`/cortes/:id`), donde la línea de contexto repetiría el título. */
  protected readonly enGeneral = signal(esGeneral(this.router.url));

  protected readonly actual = this.corteActual.corte;
  protected readonly conocido = computed(() => this.cortesConocidos.delCorte(this.corteId()));
  protected readonly periodo = computed(() => {
    const corte = this.conocido();
    // Las fechas de sus vales, no la semana calculada (AP-442); sin preparar, «Corte por preparar» (AP-444)
    return corte ? nombreDelCorte(corte) : '';
  });
  protected readonly etapa = computed(() => {
    const corte = this.actual();
    return corte ? pasoActual(corte) : null;
  });

  protected readonly pestanas = computed<Pestana[]>(() => {
    const corte = this.actual();
    const todas: (Pestana | null)[] = [
      // «General» y no «Resumen», que es la pantalla del menú y de las migas (F13, AP-456)
      { texto: 'General', ruta: '.', exacta: true, contador: null, queCuenta: '' },
      {
        texto: 'Estado de cuenta',
        ruta: 'estado-cuenta',
        exacta: false,
        contador: corte?.etapas?.liquidacionesPorDecidir ?? null,
        queCuenta: 'liquidaciones por decidir',
      },
      { texto: 'Cruces', ruta: 'cruces', exacta: false, contador: corte?.checklistCierre?.debilesPendientes ?? null, queCuenta: 'por confirmar' },
      { texto: 'Errores', ruta: 'errores', exacta: false, contador: corte?.checklistCierre?.erroresAbiertos ?? null, queCuenta: 'abiertos' },
      { texto: 'Vales', ruta: 'vales', exacta: false, contador: null, queCuenta: '' },
      this.sesion.tieneRol(VEN_EL_ERP)
        ? { texto: 'Archivo para el ERP', ruta: 'erp', exacta: false, contador: null, queCuenta: '' }
        : null,
      { texto: 'Exportables', ruta: 'exportables', exacta: false, contador: null, queCuenta: '' },
    ];
    return todas.filter((pestana): pestana is Pestana => pestana !== null);
  });

  constructor() {
    effect(() => {
      this.corteActual.usar(Number(this.corteId()));
      this.cortesConocidos.pedir(this.corteId());
    });
    // Al cambiar de pestaña (no al cambiar solo los filtros), el corte se vuelve a pedir: los contadores dicen lo de ahora
    let caminoAnterior: string | null = null;
    this.router.events
      .pipe(
        filter((evento) => evento instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe((evento) => {
        const camino = evento.urlAfterRedirects.split(/[?#]/)[0];
        if (caminoAnterior !== null && camino !== caminoAnterior) {
          void this.corteActual.recargar().catch(() => undefined);
        }
        caminoAnterior = camino;
        this.enGeneral.set(esGeneral(camino));
      });
  }
}

/** `/cortes/7` y no `/cortes/7/errores`: la pestaña «General» del corte. */
function esGeneral(url: string): boolean {
  return /^\/cortes\/[^/]+\/?$/.test(url.split(/[?#]/)[0]);
}
