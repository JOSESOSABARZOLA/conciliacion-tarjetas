import { A11yModule } from '@angular/cdk/a11y';
import { BreakpointObserver } from '@angular/cdk/layout';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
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
 * dos casos, al abrirse recibe el foco, Esc lo cierra y al cerrarse el foco vuelve a lo que lo abrió.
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
        #panel
        class="panel"
        [class.panel--encima]="encima()"
        [attr.role]="encima() ? 'dialog' : 'region'"
        [attr.aria-modal]="encima() ? 'true' : null"
        [attr.aria-labelledby]="idDelTitulo"
        tabindex="-1"
        [cdkTrapFocus]="encima()"
        (keydown.escape)="cerrar.emit()"
      >
        <header class="cabecera">
          <div>
            @if (sobretitulo()) {
              <p class="sobretitulo">{{ sobretitulo() }}</p>
            }
            <h2 class="titulo-seccion" [id]="idDelTitulo">{{ titulo() }}</h2>
          </div>
          <button mat-icon-button type="button" [attr.aria-label]="textoDeCerrar()" (click)="cerrar.emit()">
            <conc-icono nombre="cerrar" />
          </button>
        </header>
        <div class="cuerpo"><ng-content /></div>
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
      top: calc(var(--conc-alto-barra) + 16px);
      max-height: calc(100dvh - var(--conc-alto-barra) - 32px);
      overflow-y: auto;
      box-sizing: border-box;
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
      outline: none;
    }
    .panel--encima {
      position: fixed;
      top: 0;
      right: 0;
      bottom: 0;
      z-index: var(--conc-capa-panel);
      width: min(440px, 100vw);
      max-height: none;
      border-radius: 0;
      border-width: 0 0 0 1px;
      box-shadow: var(--conc-sombra-panel);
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
      z-index: var(--conc-capa-fija);
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-4) var(--conc-espacio-4) var(--conc-espacio-3) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border-bottom: 1px solid var(--conc-separador);
    }
    .sobretitulo {
      margin: 0 0 var(--conc-espacio-1);
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
      font-weight: 600;
      color: var(--conc-texto-secundario);
    }
    .cuerpo {
      padding: var(--conc-espacio-4) var(--conc-espacio-5) var(--conc-espacio-5);
    }
  `,
})
export class PanelLateral {
  readonly titulo = input.required<string>();
  readonly sobretitulo = input<string | null>(null);
  readonly abierto = input(false);
  readonly textoDeCerrar = input('Cerrar el detalle');
  readonly cerrar = output<void>();

  protected readonly idDelTitulo = `panel-lateral-${++siguienteId}`;
  protected readonly encima = toSignal(
    inject(BreakpointObserver)
      .observe(PANEL_ENCIMA)
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly injector = inject(Injector);
  /** Lo que tenía el foco al abrirse: allí vuelve al cerrarse. */
  private origen: HTMLElement | null = null;

  /**
   * Al cerrarse, el foco vuelve a lo que lo tenía. Si el panel se abrió al llegar, desde la dirección, y no había nada con
   * el foco (o ya no está en la pantalla), va al título, como al llegar (UXQ-04, AP-431; UXK-13).
   */
  private devolverElFoco(origen: HTMLElement): void {
    if (origen !== document.body && origen.isConnected) {
      origen.focus();
      return;
    }
    const titulo = document.querySelector<HTMLElement>('main h1');
    titulo?.setAttribute('tabindex', '-1');
    titulo?.focus({ preventScroll: true });
  }

  constructor() {
    effect(() => {
      const abierto = this.abierto();
      untracked(() => {
        if (abierto) {
          this.origen ??= document.activeElement instanceof HTMLElement ? document.activeElement : null;
          afterNextRender({ write: () => this.panel()?.nativeElement.focus() }, { injector: this.injector });
        } else if (this.origen) {
          const origen = this.origen;
          this.origen = null;
          afterNextRender({ write: () => this.devolverElFoco(origen) }, { injector: this.injector });
        }
      });
    });
  }
}
