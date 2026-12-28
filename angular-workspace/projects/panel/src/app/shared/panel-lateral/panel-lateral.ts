import { A11yModule } from '@angular/cdk/a11y';
import { BreakpointObserver } from '@angular/cdk/layout';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { map } from 'rxjs';
import { Icono } from '../icono/icono';
import { hasta, PUNTOS_DE_CORTE } from '../medidas/medidas';

/** Por debajo de este ancho no cabe junto a la lista: se abre encima, como diálogo lateral. */
export const PANEL_ENCIMA = hasta(PUNTOS_DE_CORTE.escritorio);

let siguienteId = 0;

/**
 * El detalle junto a la lista, sin perderla (rediseño, plan §6; UI_DESIGN_GUIDELINES §5, paneles laterales). En
 * pantalla ancha es una región al lado de la lista; en pantalla estrecha, un diálogo lateral que atrapa el foco. En los
 * dos casos, al abrirse el foco va a su botón de cerrar, Esc lo cierra y al cerrarse el foco vuelve a lo que lo abrió.
 *
 * La pantalla lo pone dentro de un `.lista-con-panel` junto a su lista y decide cuándo está abierto.
 */
@Component({
  selector: 'conc-panel-lateral',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [A11yModule, MatButtonModule, Icono],
  template: `
    @if (abierto()) {
      @if (encima()) {
        <div class="velo" (click)="cerrar.emit()" aria-hidden="true"></div>
      }
      <aside
        class="panel"
        #panel
        [class.panel--encima]="encima()"
        [class.panel--amplio]="amplio()"
        [attr.role]="encima() ? 'dialog' : 'region'"
        [attr.aria-modal]="encima() ? 'true' : null"
        [attr.aria-labelledby]="sobretitulo() ? idDelSobretitulo + ' ' + idDelTitulo : idDelTitulo"
        tabindex="-1"
        [cdkTrapFocus]="encima()"
        (keydown.escape)="cerrar.emit()"
      >
        <header class="cabecera">
          @if (sobretitulo()) {
            <p class="sobretitulo" [id]="idDelSobretitulo">{{ sobretitulo() }}</p>
          }
          <h2 class="titulo" [class.titulo--debajo]="sobretitulo()" [id]="idDelTitulo">{{ titulo() }}</h2>
          <div class="controles">
            <ng-content select="[panel-navegacion]" />
            <button #botonCerrar mat-icon-button type="button" [attr.aria-label]="textoDeCerrar()" (click)="cerrar.emit()">
              <conc-icono nombre="cerrar" />
            </button>
          </div>
        </header>
        <div class="cuerpo"><ng-content /></div>
        <footer class="pie"><ng-content select="[panel-acciones]" /></footer>
      </aside>
    }
  `,
  styles: `
    :host {
      display: contents;
    }
    .panel {
      align-self: start;
      position: sticky;
      top: calc(var(--conc-alto-barra) + var(--conc-espacio-4));
      max-height: calc(100dvh - var(--conc-alto-barra) - var(--conc-espacio-8));
      overflow-y: auto;
      /* Lo que recibe el foco no queda debajo de la cabecera ni del pie, que son fijos (WCAG 2.4.11) */
      scroll-padding-block: calc(3 * var(--conc-espacio-8));
      box-sizing: border-box;
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
      outline: none;
      animation: entrar-al-lado var(--conc-duracion-media) var(--conc-curva);
    }
    /* Encima, el panel ocupa el alto de la ventana y se desplaza por dentro (F1 de la fase 04, AP-476). Con «start», un
       hijo de la rejilla en posición fija se encoge a su contenido aunque tenga «top» y «bottom»: el final quedaba fuera
       de la vista y la rueda movía la página de detrás. */
    .panel--encima {
      position: fixed;
      top: 0;
      right: 0;
      bottom: 0;
      z-index: var(--conc-capa-panel);
      align-self: stretch;
      width: min(var(--conc-ancho-panel-max), 100vw);
      max-height: none;
      overscroll-behavior: contain;
      border-radius: 0;
      border-width: 0 0 0 1px;
      box-shadow: var(--conc-sombra-panel);
      animation-name: deslizar-desde-la-derecha;
    }
    .panel--encima.panel--amplio {
      width: min(var(--conc-ancho-panel-amplio), 100vw);
    }
    /* Al entrar, 200 ms con la curva única: encima se desliza 24 px; al lado aparece. Sin movimiento si el sistema lo
       pide: la duración media vale 0 ms (DESIGN.md, Movimiento). */
    @keyframes deslizar-desde-la-derecha {
      from {
        transform: translateX(var(--conc-espacio-6));
        opacity: 0;
      }
    }
    @keyframes entrar-al-lado {
      from {
        opacity: 0;
      }
    }
    .velo {
      position: fixed;
      inset: 0;
      z-index: var(--conc-capa-velo);
      background: var(--conc-velo);
    }
    .cabecera {
      position: sticky;
      top: 0;
      /* Por encima de lo fijo del cuerpo (la cabecera de sus tablas), que si no la tapa al desplazarse */
      z-index: calc(var(--conc-capa-fija) + 1);
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
      column-gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-3) var(--conc-espacio-3) var(--conc-espacio-3) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border-bottom: 1px solid var(--conc-separador);
    }
    /* La misma anatomía que las ventanas (DESIGN.md, Paneles laterales; F14 de la fase 04, AP-476): el tipo de objeto en
       Ayuda y el título, con su identificador, en «Título de diálogo» */
    .sobretitulo {
      margin: 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .titulo {
      margin: 0;
      font: var(--conc-tipo-titulo-dialogo);
      color: var(--conc-texto);
      overflow-wrap: anywhere;
    }
    /* El título, debajo y a todo el ancho: con la navegación al lado, en 320 px se partía en cuatro líneas */
    .titulo--debajo {
      grid-row: 2;
      grid-column: 1 / -1;
    }
    .controles {
      grid-row: 1;
      grid-column: 2;
      display: flex;
      align-items: center;
    }
    .cuerpo {
      padding: var(--conc-espacio-4) var(--conc-espacio-5) var(--conc-espacio-5);
    }
    /* Las acciones del objeto, al pie y siempre a la vista (DESIGN.md, Paneles laterales). Sin acciones, no ocupa sitio. */
    .pie {
      position: sticky;
      bottom: 0;
      z-index: calc(var(--conc-capa-fija) + 1);
      display: flex;
      flex-wrap: wrap;
      justify-content: flex-end;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-3) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
    }
    .pie:empty {
      display: none;
    }
  `,
})
export class PanelLateral {
  readonly titulo = input.required<string>();
  readonly sobretitulo = input<string | null>(null);
  readonly abierto = input(false);
  readonly textoDeCerrar = input('Cerrar el detalle');
  /** 560 px en lugar de 320–420: solo el rastro del error y la liquidación con su movimiento (UXM-18; M-01, AP-472). */
  readonly amplio = input(false);
  /**
   * El selector del registro abierto en su lista. Si al cerrarse ya no es el que abrió el panel, porque se pasó a otro o
   * porque su botón desapareció al decidirlo, el foco vuelve a él.
   */
  readonly volverA = input<string | null>(null);
  readonly cerrar = output<void>();

  protected readonly idDelTitulo = `panel-lateral-${++siguienteId}`;
  /** Con sobretítulo, el nombre del panel lo lleva delante: «Rastro del error Vale 916583 · …». */
  protected readonly idDelSobretitulo = `${this.idDelTitulo}-sobretitulo`;
  protected readonly encima = toSignal(
    inject(BreakpointObserver)
      .observe(PANEL_ENCIMA)
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  /** El elemento y no el botón de Material, que es lo que daría la referencia sola. */
  private readonly botonCerrar = viewChild('botonCerrar', { read: ElementRef<HTMLElement> });
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly injector = inject(Injector);
  /** Lo que tenía el foco al abrirse: allí vuelve al cerrarse. */
  private origen: HTMLElement | null = null;
  /** El registro con que se abrió y el último que se vio: con `volverA`. */
  private primerRegistro: string | null = null;
  private ultimoRegistro: string | null = null;
  /** Mientras la persona no toque nada, el panel que crece sigue entrando entero en la vista. */
  private dejarDeSeguir: (() => void) | null = null;

  /**
   * Al cerrarse, el foco vuelve a lo que lo tenía. Si el panel se abrió al llegar, desde la dirección, y no había nada con
   * el foco (o ya no está en la pantalla), va al título, como al llegar (UXQ-04, AP-431; UXK-13).
   */
  private alAbrir(): void {
    // Al lado de la lista, el panel entra entero en la vista, con su pie y sus acciones (F38 y F45, AP-485): si la lista
    // empieza a media pantalla, se desplaza lo justo. Encima ya ocupa el alto de la ventana.
    const panel = this.panel()?.nativeElement;
    if (panel && !this.encima()) {
      panel.scrollIntoView?.({ block: 'nearest' });
      this.seguirAlCrecer(panel);
    }
    // Si se abrió con un paso para decidir, el foco ya está en su primer campo
    if (!panel?.contains(document.activeElement)) {
      this.botonCerrar()?.nativeElement.focus({ preventScroll: true });
    }
  }

  /**
   * El contenido puede llegar con el panel ya abierto (las filas del archivo, el rastro) y hacerlo crecer por debajo
   * de la vista. Hasta que la persona use la rueda, el teclado o el puntero, se vuelve a desplazar lo justo; desde ahí,
   * la página es suya.
   */
  private seguirAlCrecer(panel: HTMLElement): void {
    this.dejarDeSeguir?.();
    if (typeof ResizeObserver === 'undefined') {
      return;
    }
    const observador = new ResizeObserver(() => panel.scrollIntoView?.({ block: 'nearest' }));
    observador.observe(panel);
    const eventos = ['wheel', 'keydown', 'pointerdown', 'touchstart'] as const;
    const parar = (): void => {
      observador.disconnect();
      eventos.forEach((evento) => removeEventListener(evento, parar, true));
      this.dejarDeSeguir = null;
    };
    eventos.forEach((evento) => addEventListener(evento, parar, { capture: true, passive: true }));
    this.dejarDeSeguir = parar;
  }

  private devolverElFoco(origen: HTMLElement): void {
    const esElMismo = this.primerRegistro === this.ultimoRegistro;
    if (esElMismo && origen !== document.body && origen.isConnected) {
      origen.focus();
      return;
    }
    const registro = this.ultimoRegistro && !(esElMismo && origen === document.body)
      ? document.querySelector<HTMLElement>(this.ultimoRegistro)
      : null;
    if (registro) {
      registro.focus();
      return;
    }
    const titulo = document.querySelector<HTMLElement>('main h1');
    titulo?.setAttribute('tabindex', '-1');
    titulo?.focus({ preventScroll: true });
  }

  constructor() {
    inject(DestroyRef).onDestroy(() => this.dejarDeSeguir?.());
    effect(() => {
      const registro = this.volverA();
      if (this.abierto() && registro) {
        this.primerRegistro ??= registro;
        this.ultimoRegistro = registro;
      }
    });
    effect(() => {
      const abierto = this.abierto();
      untracked(() => {
        if (!abierto) {
          this.dejarDeSeguir?.();
        }
        if (abierto) {
          this.origen ??= document.activeElement instanceof HTMLElement ? document.activeElement : null;
          // Al abrirse, el foco va a «Cerrar», como en las ventanas (DESIGN.md, Ventanas · Foco; F14, AP-476)
          afterNextRender({ write: () => this.alAbrir() }, { injector: this.injector });
        } else if (this.origen) {
          const origen = this.origen;
          this.origen = null;
          afterNextRender(
            {
              write: () => {
                this.devolverElFoco(origen);
                this.primerRegistro = this.ultimoRegistro = null;
              },
            },
            { injector: this.injector },
          );
        }
      });
    });
  }
}
