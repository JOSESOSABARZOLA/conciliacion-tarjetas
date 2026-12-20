import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { BreakpointObserver } from '@angular/cdk/layout';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatTabsModule } from '@angular/material/tabs';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';
import { CortesConocidos } from '../../core/marco/cortes-conocidos';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { estadoLegible, RolDeEstado } from '../../shared/estado/catalogo-de-estados';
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
  /** El papel del contador cuando hay algo pendiente: el del estado que cuenta, en el catálogo (F12, AP-454). */
  papel: RolDeEstado;
  /** Un segundo indicador con su propio texto, sin sumarlo al contador: «1 por revisar» (F1 de la crítica 2). */
  aparte: { cuantos: number; texto: string } | null;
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
/** Donde las siete pestañas, con sus contadores, ya no caben en una fila junto al menú lateral. */
const PANTALLA_SIN_PESTANAS = hasta(PUNTOS_DE_CORTE.escritorio);

@Component({
  selector: 'conc-espacio-del-corte',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatTabsModule, NgTemplateOutlet, RouterLink, RouterLinkActive, RouterOutlet, EtiquetaDeEstado],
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
      <ng-template #contenido let-pestana>
        {{ pestana.texto }}
        @if (pestana.contador !== null) {
          <span class="solo-lector">, </span>
          <span [class]="pestana.contador > 0 ? 'contador contador--' + pestana.papel : 'contador'">{{ pestana.contador }}</span>
          <span class="solo-lector"> {{ pestana.queCuenta }}</span>
        }
        @if (pestana.aparte; as aparte) {
          <span class="solo-lector">, </span>
          <span class="contador contador--advertencia">{{ aparte.cuantos }} {{ aparte.texto }}</span>
        }
      </ng-template>
      @if (estrecha()) {
        <!-- Por debajo de 1280 px las siete pestañas no caben: van en varias filas, todas a la vista con sus contadores,
             en lugar de desplazarse con flechas y ocultar la elegida (F22 de la crítica del UX-07, AP-454) -->
        <nav class="pestanas-estrechas" aria-label="Pantallas del corte">
          <ul>
            @for (pestana of pestanas(); track pestana.ruta) {
              <li>
                <a
                  [routerLink]="pestana.ruta"
                  routerLinkActive="elegida"
                  ariaCurrentWhenActive="page"
                  [routerLinkActiveOptions]="{ exact: pestana.exacta }"
                  ><ng-container *ngTemplateOutlet="contenido; context: { $implicit: pestana }"
                /></a>
              </li>
            }
          </ul>
        </nav>
        <div class="panel-del-corte">
          <router-outlet />
        </div>
      } @else {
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
              ><ng-container *ngTemplateOutlet="contenido; context: { $implicit: pestana }"
            /></a>
          }
        </nav>
        <mat-tab-nav-panel #panel>
          <router-outlet />
        </mat-tab-nav-panel>
      }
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
    .pestanas-estrechas {
      margin-bottom: var(--conc-espacio-5);
      padding-bottom: var(--conc-espacio-2);
      border-bottom: var(--conc-borde-ancho) solid var(--conc-borde);
    }
    .pestanas-estrechas ul {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-1);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .pestanas-estrechas a {
      display: inline-flex;
      align-items: center;
      min-height: var(--conc-alto-control);
      padding: 0 var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
      font: var(--conc-tipo-cuerpo);
      font-weight: var(--conc-peso-dato);
      color: var(--conc-texto);
      text-decoration: none;
    }
    .pestanas-estrechas a:hover {
      background: var(--conc-fila-hover);
    }
    /* La elegida, como el elemento elegido del sistema: Azul VERIS suave, texto en Tinta marina y seminegrita */
    .pestanas-estrechas a.elegida {
      font-weight: var(--conc-peso-semi);
      background: var(--conc-marca-suave);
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
    /* Cada contador en el papel de lo que cuenta: decidir y confirmar piden una decisión (advertencia); un error
       abierto, una corrección (peligro). Con cero, neutro (F12) */
    .contador--advertencia {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .contador--peligro {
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
  private readonly medios = inject(BreakpointObserver);
  /** Por debajo de 1280 px las pestañas van en varias filas (F22). */
  protected readonly estrecha = toSignal(
    this.medios.observe(PANTALLA_SIN_PESTANAS).pipe(map((estado) => estado.matches)),
    { initialValue: this.medios.isMatched(PANTALLA_SIN_PESTANAS) },
  );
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
    // Sin contador hasta que la etapa que produce el dato esté hecha: un «0» antes de saberse parece «nada pendiente»
    // (F3 de la crítica 2, como «Se sabe al conciliar» en la lista del cierre)
    const siSeSabe = (cuantos: number | null | undefined, hecha: boolean | undefined): number | null =>
      cuantos === null || cuantos === undefined || (cuantos === 0 && !hecha) ? null : cuantos;
    const porDecidir = siSeSabe(corte?.etapas?.liquidacionesPorDecidir, corte?.etapas?.preparada);
    const porRevisar = corte?.etapas?.liquidacionesPorRevisar ?? 0;
    const sinContador = { contador: null, queCuenta: '', papel: 'neutro', aparte: null } as const;
    const todas: (Pestana | null)[] = [
      // «General» y no «Resumen», que es la pantalla del menú y de las migas (F13, AP-456)
      { texto: 'General', ruta: '.', exacta: true, ...sinContador },
      {
        texto: 'Estado de cuenta',
        ruta: 'estado-cuenta',
        exacta: false,
        // Las de varias acreditaciones van aparte (F1): con alguna por revisar y ninguna por decidir, solo ese indicador
        contador: porDecidir === 0 && porRevisar > 0 ? null : porDecidir,
        queCuenta: 'liquidaciones por decidir',
        papel: estadoLegible('semaforo-estado-cuenta', 'AMARILLO').rol,
        aparte: porRevisar > 0 ? { cuantos: porRevisar, texto: 'por revisar' } : null,
      },
      {
        texto: 'Cruces',
        ruta: 'cruces',
        exacta: false,
        contador: siSeSabe(corte?.checklistCierre?.debilesPendientes, corte?.etapas?.conciliada),
        queCuenta: 'por confirmar',
        papel: estadoLegible('cruce', 'PROPUESTO').rol,
        aparte: null,
      },
      {
        texto: 'Errores',
        ruta: 'errores',
        exacta: false,
        contador: siSeSabe(corte?.checklistCierre?.erroresAbiertos, corte?.etapas?.conciliada),
        queCuenta: 'abiertos',
        papel: estadoLegible('error', 'ABIERTO').rol,
        aparte: null,
      },
      { texto: 'Vales', ruta: 'vales', exacta: false, ...sinContador },
      this.sesion.tieneRol(VEN_EL_ERP)
        ? { texto: 'Archivo para el ERP', ruta: 'erp', exacta: false, ...sinContador }
        : null,
      { texto: 'Exportables', ruta: 'exportables', exacta: false, ...sinContador },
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
