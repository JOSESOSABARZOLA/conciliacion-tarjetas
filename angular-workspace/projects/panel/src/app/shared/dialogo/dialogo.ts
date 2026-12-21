import { hasModifierKey } from '@angular/cdk/keycodes';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { filter } from 'rxjs';
import { Alerta } from '../alerta/alerta';
import { Diagnostico, TarjetaDeDiagnostico } from '../diagnostico/diagnostico';
import { Icono } from '../icono/icono';

/** Los campos de un formulario, por orden de preferencia para el foco inicial. */
const CAMPOS = ['input:not([type="hidden"]):not([disabled])', 'textarea:not([disabled])', 'mat-select', 'select'];
/** Los campos de texto cuyo contenido no se debe perder al cerrar. */
const TEXTOS = ['textarea', 'input:not([type])', 'input[type="text"]', 'input[type="search"]', 'input[type="number"]'];

/**
 * Los campos no válidos tras enviar. Material no marca `aria-invalid` en un obligatorio vacío (lo dice `aria-required`):
 * su `mat-form-field` sí queda en estado de error. Un grupo de casillas no válido (`fieldset` con `aria-invalid`) lleva el
 * foco a su primera casilla, y una casilla obligatoria sin marcar, a ella (F12, AP-476).
 */
const NO_VALIDOS = [
  '.mat-form-field-invalid input',
  '.mat-form-field-invalid textarea',
  '.mat-form-field-invalid mat-select',
  'fieldset[aria-invalid="true"] input',
  'mat-checkbox.ng-invalid.ng-touched input',
  ':not(fieldset)[aria-invalid="true"]',
];

/** Los mismos selectores, solo dentro del contenido de la ventana. */
function enElContenido(selectores: readonly string[]): string {
  return selectores.map((selector) => `.contenido ${selector}`).join(', ');
}

/**
 * UXC-38 (N-01, AP-472): el armazón de toda ventana modal, sobre `MatDialog` (DESIGN.md, «Ventanas contextuales»).
 * - **Encabezado:** sobretítulo opcional, el título (`h2`, enlazado por `aria-labelledby`) y el botón de cerrar.
 * - **Contenido** (`mat-dialog-content`): lo que pone la ventana; se desplaza por dentro.
 * - **Acciones** (`mat-dialog-actions`): lo marcado con `dialogo-acciones`, «Cancelar» primero.
 *
 * Hace cumplir las reglas comunes: el foco empieza en `cdkFocusInitial`, si no en el primer campo y si no en la acción
 * segura (nunca en la de peligro); Esc, el velo y cerrar no cierran mientras `ocupado`; si hay texto escrito, avisan
 * dentro de la misma ventana antes de perderlo (UXM-22); el error del servidor va encima de las acciones.
 * Se abre con `abrirDialogo()`, que le da el id del título.
 */
@Component({
  selector: 'conc-dialogo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatDialogModule, MatButtonModule, Alerta, TarjetaDeDiagnostico, Icono],
  template: `
    <header class="cabecera">
      <div class="textos">
        @if (sobretitulo(); as texto) {
          <p class="sobretitulo">{{ texto }}</p>
        }
        <h2 class="titulo" [id]="idDelTitulo">{{ titulo() }}</h2>
      </div>
      <button
        mat-icon-button
        type="button"
        aria-label="Cerrar"
        [disabled]="ocupado()"
        [disabledInteractive]="true"
        (click)="pedirCierre()"
      >
        <conc-icono nombre="cerrar" />
      </button>
    </header>
    <mat-dialog-content class="contenido"><ng-content /></mat-dialog-content>
    @if (avisoDeDescartar()) {
      <div class="zona">
        <conc-alerta papel="advertencia" variante="linea" anunciar="alerta" titulo="Tiene un texto escrito. Si cierra, se pierde.">
          <div accion class="botones-del-aviso">
            <button mat-stroked-button type="button" class="seguir" (click)="seguirEscribiendo()">Seguir escribiendo</button>
            <button mat-button type="button" (click)="descartar()">Descartar y cerrar</button>
          </div>
        </conc-alerta>
      </div>
    }
    @if (error(); as diagnostico) {
      <div class="zona"><conc-diagnostico [diagnostico]="diagnostico" /></div>
    }
    <mat-dialog-actions align="end" class="acciones"><ng-content select="[dialogo-acciones]" /></mat-dialog-actions>
  `,
  styles: `
    :host {
      display: contents;
    }
    .cabecera {
      display: flex;
      flex-shrink: 0;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-4) var(--conc-espacio-3) var(--conc-espacio-3) var(--conc-espacio-6);
      border-bottom: var(--conc-borde-ancho) solid var(--conc-separador);
    }
    .textos {
      min-width: 0;
    }
    .sobretitulo {
      margin: 0 0 var(--conc-espacio-1);
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .titulo {
      margin: 0;
      font: var(--conc-tipo-titulo-dialogo);
      color: var(--conc-texto);
      overflow-wrap: anywhere;
    }
    .zona {
      flex-shrink: 0;
      padding: 0 var(--conc-espacio-6) var(--conc-espacio-4);
    }
    .zona conc-diagnostico {
      display: block;
    }
    .botones-del-aviso {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
      margin-top: var(--conc-espacio-2);
    }
    .acciones {
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
    }
  `,
})
export class Dialogo {
  readonly titulo = input.required<string>();
  readonly sobretitulo = input<string | null>(null);
  /** Mientras guarda: Esc, el velo y cerrar no hacen nada. */
  readonly ocupado = input(false);
  /** El error del servidor al guardar, encima de las acciones. Lo escrito se conserva. */
  readonly error = input<Diagnostico | null>(null);
  /** Si avisa antes de perder lo escrito en un campo de texto (UXM-22). */
  readonly protegerTexto = input(true);

  private readonly ref = inject<MatDialogRef<unknown>>(MatDialogRef);
  private readonly raiz = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  protected readonly idDelTitulo = `${this.ref.id}-titulo`;
  protected readonly avisoDeDescartar = signal(false);
  /** Lo que tenía el foco cuando apareció el aviso: allí vuelve al seguir escribiendo. */
  private focoAntesDelAviso: HTMLElement | null = null;

  constructor() {
    const destruido = inject(DestroyRef);
    this.ref
      .keydownEvents()
      .pipe(
        filter((evento) => evento.key === 'Escape' && !hasModifierKey(evento)),
        takeUntilDestroyed(destruido),
      )
      .subscribe((evento) => {
        evento.preventDefault();
        if (this.avisoDeDescartar()) {
          this.seguirEscribiendo();
        } else {
          this.pedirCierre();
        }
      });
    this.ref
      .backdropClick()
      .pipe(takeUntilDestroyed(destruido))
      .subscribe(() => this.pedirCierre());
    afterNextRender(() => {
      this.enfocarAlAbrir();
      this.vigilarElEnvio(destruido);
    });
  }

  /** Cerrar sin efecto: lo usan cerrar, Esc, el velo y el «Cancelar» de la ventana. */
  pedirCierre(): void {
    if (this.ocupado() || this.avisoDeDescartar()) {
      return;
    }
    if (this.protegerTexto() && this.hayTextoEscrito()) {
      const activo = document.activeElement;
      this.focoAntesDelAviso = activo instanceof HTMLElement ? activo : null;
      this.avisoDeDescartar.set(true);
      afterNextRender(() => this.raiz.nativeElement.querySelector<HTMLElement>('.seguir')?.focus(), { injector: this.injector });
      return;
    }
    this.ref.close();
  }

  protected seguirEscribiendo(): void {
    this.avisoDeDescartar.set(false);
    const destino = this.focoAntesDelAviso ?? this.campos()[0] ?? null;
    afterNextRender(() => destino?.focus(), { injector: this.injector });
  }

  protected descartar(): void {
    this.ref.close();
  }

  /** El anfitrión: con `display: contents` no tiene caja, pero contiene las tres partes de la ventana. */
  private ventana(): HTMLElement {
    return this.raiz.nativeElement;
  }

  private campos(): HTMLElement[] {
    return Array.from(this.ventana().querySelectorAll<HTMLElement>(enElContenido(CAMPOS)));
  }

  private hayTextoEscrito(): boolean {
    return Array.from(this.ventana().querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(enElContenido(TEXTOS))).some(
      (campo) => campo.value.trim() !== '',
    );
  }

  /**
   * Al enviar con errores, el foco va al primer campo marcado como no válido (DESIGN.md, Validación; D-F3-1, AP-474):
   * los formularios de las ventanas son cortos y no llevan resumen de errores. Si el envío es válido, no hace nada.
   */
  private vigilarElEnvio(destruido: DestroyRef): void {
    const formulario = this.ventana().closest('form');
    if (!formulario) {
      return;
    }
    const alEnviar = (): void => {
      afterNextRender(
        () => this.ventana().querySelector<HTMLElement>(enElContenido(NO_VALIDOS))?.focus(),
        { injector: this.injector },
      );
    };
    formulario.addEventListener('submit', alEnviar);
    destruido.onDestroy(() => formulario.removeEventListener('submit', alEnviar));
  }

  /** El foco inicial: el marcado, el campo elegido o el primero, y si no hay campos, la acción segura. */
  private enfocarAlAbrir(): void {
    const ventana = this.ventana();
    const destino =
      ventana.querySelector<HTMLElement>('[cdkFocusInitial]') ??
      ventana.querySelector<HTMLElement>('.contenido input[type="radio"]:checked') ??
      this.campos()[0] ??
      ventana.querySelector<HTMLElement>('.acciones button:not(.boton-peligro):not([disabled])');
    destino?.focus();
  }
}
