import { hasModifierKey } from '@angular/cdk/keycodes';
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
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Alerta } from '../alerta/alerta';
import { Diagnostico, TarjetaDeDiagnostico } from '../diagnostico/diagnostico';
import { CAMPOS, NO_VALIDOS, TEXTOS } from '../formulario/campos';

/** Un formulario con su paso: lo que la pantalla usa para no perder lo escrito al cerrar o cambiar de registro. */
export interface FormularioDelPaso {
  /** Sale ya, o avisa dentro del paso si hay un texto escrito. `siSeQueda` se llama si la persona sigue escribiendo. */
  pedirSalida(salir: () => void, siSeQueda?: () => void): void;
  /** Si salir ahora perdería un texto escrito. */
  perderiaTexto(): boolean;
}

let siguienteId = 0;

/**
 * M07: decidir dentro del panel lateral, sin una ventana encima (DESIGN.md, «Decidir dentro del panel»). Es el armazón de
 * un formulario que va al final del contenido del panel: su título, sus campos, su error y, fijos abajo en el lugar del
 * pie, «Cancelar» y la acción. El formulario lo envuelve, como a `conc-dialogo`.
 *
 * Hace cumplir las reglas comunes: el foco empieza en el primer campo y, al enviar con errores, va al primero no válido;
 * Esc, desde cualquier punto del panel, deja el paso y no cierra el panel; con un texto escrito, avisa antes de perderlo;
 * mientras guarda, no se sale.
 */
@Component({
  selector: 'conc-paso-de-decision',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta, MatButtonModule, TarjetaDeDiagnostico],
  host: { role: 'group', '[attr.aria-labelledby]': 'idDelTitulo' },
  template: `
    <h3 class="titulo-seccion titulo" [id]="idDelTitulo">{{ titulo() }}</h3>
    <div class="contenido"><ng-content /></div>
    @if (salidaPendiente()) {
      <conc-alerta papel="advertencia" variante="linea" anunciar="alerta" titulo="Tiene un texto escrito. Si sale, se pierde.">
        <div accion class="botones-del-aviso">
          <button mat-stroked-button type="button" class="seguir" (click)="seguirEscribiendo()">Seguir escribiendo</button>
          <button mat-button type="button" (click)="descartar()">Descartar y salir</button>
        </div>
      </conc-alerta>
    }
    @if (error(); as diagnostico) {
      <conc-diagnostico [diagnostico]="diagnostico" />
    }
    <div class="pie-del-paso">
      <button mat-button type="button" [disabled]="guardando()" [disabledInteractive]="true" (click)="pedirSalida(dejarElPaso)">
        Cancelar
      </button>
      <button mat-flat-button type="submit" [class.boton-peligro]="destructiva()" [disabled]="guardando()" [disabledInteractive]="true">
        {{ guardando() ? 'Guardando…' : accion() }}
      </button>
    </div>
  `,
  styles: `
    :host {
      display: block;
      margin-top: var(--conc-espacio-5);
      padding-top: var(--conc-espacio-4);
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
    }
    .titulo {
      margin: 0 0 var(--conc-espacio-2);
    }
    conc-alerta,
    conc-diagnostico {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .botones-del-aviso {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
      margin-top: var(--conc-espacio-2);
    }
    /* Ocupa el lugar del pie del panel: pegado abajo y de borde a borde, con las mismas medidas */
    .pie-del-paso {
      position: sticky;
      bottom: 0;
      z-index: calc(var(--conc-capa-fija) + 1);
      display: flex;
      flex-wrap: wrap;
      justify-content: flex-end;
      gap: var(--conc-espacio-2);
      margin: 0 calc(-1 * var(--conc-espacio-5)) calc(-1 * var(--conc-espacio-5));
      padding: var(--conc-espacio-3) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
    }
  `,
})
export class PasoDeDecision implements FormularioDelPaso {
  readonly titulo = input.required<string>();
  /** El verbo del botón que decide. */
  readonly accion = input.required<string>();
  /** Descarta, rechaza o anula: botón de peligro. */
  readonly destructiva = input(false);
  readonly guardando = input(false);
  /** Lo que respondió el servidor al decidir. Lo escrito se conserva. */
  readonly error = input<Diagnostico | null>(null);
  /** Se deja el paso sin decidir: el panel vuelve a sus acciones. */
  readonly cancelar = output<void>();

  protected readonly idDelTitulo = `paso-de-decision-${++siguienteId}`;
  /** Lo que se iba a hacer cuando apareció el aviso del texto escrito. */
  protected readonly salidaPendiente = signal<{ salir: () => void; siSeQueda?: () => void } | null>(null);
  protected readonly dejarElPaso = (): void => this.cancelar.emit();

  private readonly raiz = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly injector = inject(Injector);
  private focoAntesDelAviso: HTMLElement | null = null;

  constructor() {
    const destruido = inject(DestroyRef);
    afterNextRender(() => {
      const panel = this.raiz.closest<HTMLElement>('aside');
      this.ponerALaVista(panel);
      this.campos(CAMPOS)[0]?.focus({ preventScroll: true });
      this.vigilarEsc(panel, destruido);
      this.vigilarElEnvio(destruido);
    });
    // El error queda encima de los botones: si el paso es largo, se desplaza hasta él
    effect(() => {
      if (this.error()) {
        afterNextRender(() => this.raiz.querySelector('conc-diagnostico')?.scrollIntoView?.({ block: 'nearest' }), {
          injector: this.injector,
        });
      }
    });
  }

  perderiaTexto(): boolean {
    return !this.guardando() && this.campos<HTMLInputElement>(TEXTOS).some((campo) => campo.value.trim() !== '');
  }

  pedirSalida(salir: () => void, siSeQueda?: () => void): void {
    if (this.guardando()) {
      siSeQueda?.();
      return;
    }
    if (!this.perderiaTexto()) {
      salir();
      return;
    }
    const pendiente = this.salidaPendiente();
    pendiente?.siSeQueda?.();
    if (!pendiente) {
      this.focoAntesDelAviso = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    }
    this.salidaPendiente.set({ salir, siSeQueda });
    afterNextRender(() => this.raiz.querySelector<HTMLElement>('.seguir')?.focus(), { injector: this.injector });
  }

  protected seguirEscribiendo(): void {
    this.salidaPendiente()?.siSeQueda?.();
    this.salidaPendiente.set(null);
    // Al campo donde se escribía; si la salida se pidió desde otro sitio, al texto
    const antes = this.focoAntesDelAviso;
    const destino = antes?.matches('input, textarea') && this.raiz.contains(antes) ? antes : this.campos(TEXTOS)[0];
    afterNextRender(() => destino?.focus(), { injector: this.injector });
  }

  protected descartar(): void {
    const pendiente = this.salidaPendiente();
    this.salidaPendiente.set(null);
    pendiente?.salir();
  }

  private campos<E extends HTMLElement = HTMLElement>(selectores: readonly string[]): E[] {
    return Array.from(this.raiz.querySelectorAll<E>(selectores.map((selector) => `.contenido ${selector}`).join(', ')));
  }

  /** El principio del paso, justo debajo de la cabecera del panel. Se mueve el panel y no la página. */
  private ponerALaVista(panel: HTMLElement | null): void {
    const cabecera = panel?.querySelector('header');
    if (panel && cabecera) {
      panel.scrollTop += this.raiz.getBoundingClientRect().top - cabecera.getBoundingClientRect().bottom;
    }
  }

  /** En la captura, antes que el Esc del panel, que lo cerraría. */
  private vigilarEsc(panel: HTMLElement | null, destruido: DestroyRef): void {
    const zona = panel ?? this.raiz;
    const alPulsar = (evento: KeyboardEvent): void => {
      if (evento.key !== 'Escape' || hasModifierKey(evento)) {
        return;
      }
      evento.preventDefault();
      evento.stopPropagation();
      if (this.salidaPendiente()) {
        this.seguirEscribiendo();
      } else {
        this.pedirSalida(this.dejarElPaso);
      }
    };
    zona.addEventListener('keydown', alPulsar, true);
    destruido.onDestroy(() => zona.removeEventListener('keydown', alPulsar, true));
  }

  private vigilarElEnvio(destruido: DestroyRef): void {
    const formulario = this.raiz.closest('form');
    const alEnviar = (): void => {
      afterNextRender(() => this.campos(NO_VALIDOS)[0]?.focus(), { injector: this.injector });
    };
    formulario?.addEventListener('submit', alEnviar);
    destruido.onDestroy(() => formulario?.removeEventListener('submit', alEnviar));
  }
}
