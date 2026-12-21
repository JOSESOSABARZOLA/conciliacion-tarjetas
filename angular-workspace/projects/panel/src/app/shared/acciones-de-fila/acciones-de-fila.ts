import { BreakpointObserver } from '@angular/cdk/layout';
import { afterNextRender, ChangeDetectionStrategy, Component, computed, ElementRef, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatBottomSheet, MAT_BOTTOM_SHEET_DATA, MatBottomSheetRef } from '@angular/material/bottom-sheet';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { map } from 'rxjs';
import { Icono } from '../icono/icono';
import { hasta, PUNTOS_DE_CORTE } from '../medidas/medidas';

/** Una acción de una fila: su verbo y qué hace. */
export interface AccionDeFila {
  texto: string;
  ejecutar: () => void;
  deshabilitada?: boolean;
  destructiva?: boolean;
}

/** Lo que recibe la hoja inferior: las acciones y de qué fila son. */
interface DatosDeLaHoja {
  acciones: AccionDeFila[];
  /** «Acciones de …», ya con la contracción: lo pone `conc-acciones-de-fila`. */
  titulo: string;
}

/** «Acciones de el corte…» no: con un nombre que empieza por «el», la contracción «del» (F41, AP-485). */
export function accionesDe(fila: string): string {
  return fila.startsWith('el ') ? `Acciones del ${fila.slice(3)}` : `Acciones de ${fila}`;
}

/** Por debajo de 720 px, las acciones van en una hoja inferior en lugar de un menú (M-06, AP-472). */
export const ACCIONES_EN_HOJA = hasta(PUNTOS_DE_CORTE.medio);

/**
 * La hoja inferior de «Acciones» en pantalla estrecha (DESIGN.md, Tablas financieras, regla 6): la lista de acciones de
 * la fila, a todo el ancho y al alcance del pulgar, con su título. No es una pieza aparte: solo la abre
 * `conc-acciones-de-fila`. Elegir una acción cierra la hoja y la ejecuta; el foco vuelve al botón que la abrió.
 *
 * Su anatomía (DESIGN.md, Hoja inferior; F16 de la fase 04, AP-476): el asa, el título en «Título de diálogo», el botón
 * de cerrar y las opciones en filas de 48 px, en Tinta marina y las destructivas en Peligro. El foco empieza en la
 * primera opción que responde, no en cerrar.
 */
@Component({
  selector: 'conc-hoja-de-acciones',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, Icono],
  template: `
    <div class="asa" aria-hidden="true"></div>
    <header class="cabecera">
      <h2 class="titulo">{{ datos.titulo }}</h2>
      <button mat-icon-button type="button" class="cerrar" aria-label="Cerrar" (click)="cerrar()">
        <conc-icono nombre="cerrar" />
      </button>
    </header>
    <div class="lista" role="group" [attr.aria-label]="datos.titulo">
      @for (accion of datos.acciones; track accion.texto; let indice = $index) {
        <button
          mat-button
          type="button"
          [disabled]="accion.deshabilitada"
          [class.destructiva]="accion.destructiva"
          [class.primera]="indice === primera"
          (click)="elegir(accion)"
        >
          {{ accion.texto }}
        </button>
      }
    </div>
  `,
  styles: `
    .asa {
      width: 2.25rem;
      height: 0.25rem;
      margin: 0 auto var(--conc-espacio-2);
      border-radius: var(--conc-radio-control);
      background: var(--conc-borde);
    }
    .cabecera {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2);
      margin-bottom: var(--conc-espacio-1);
    }
    .titulo {
      margin: 0;
      font: var(--conc-tipo-titulo-dialogo);
      color: var(--conc-texto);
      overflow-wrap: anywhere;
    }
    .lista {
      display: flex;
      flex-direction: column;
    }
    .lista button {
      justify-content: flex-start;
      min-height: 48px;
    }
    .lista button:not(:disabled) {
      color: var(--conc-texto);
    }
    .lista button.destructiva:not(:disabled) {
      color: var(--conc-peligro);
    }
  `,
})
export class HojaDeAcciones {
  protected readonly datos = inject<DatosDeLaHoja>(MAT_BOTTOM_SHEET_DATA);
  private readonly hoja = inject<MatBottomSheetRef<HojaDeAcciones>>(MatBottomSheetRef);
  /** La primera opción que responde: recibe el foco al abrirse (DESIGN.md, Hoja inferior · Comportamiento). */
  protected readonly primera = this.datos.acciones.findIndex((accion) => !accion.deshabilitada);

  constructor() {
    // El foco, a la primera opción que responde y no al botón de cerrar, que va antes (DESIGN.md, Hoja inferior)
    const raiz = inject<ElementRef<HTMLElement>>(ElementRef);
    afterNextRender(() => raiz.nativeElement.querySelector<HTMLElement>('.lista button.primera')?.focus());
  }

  protected cerrar(): void {
    this.hoja.dismiss();
  }

  protected elegir(accion: AccionDeFila): void {
    this.hoja.afterDismissed().subscribe(() => accion.ejecutar());
    this.hoja.dismiss();
  }
}

/**
 * Las acciones de una fila, al final (CUI-09; UI_DESIGN_GUIDELINES §5): hasta dos, como botones; más, en «Acciones» con
 * el nombre de la fila para el lector de pantalla: un menú desde 720 px y una hoja inferior por debajo (M-06). En los dos
 * casos, la acción elegida se ejecuta al cerrarse, con el foco ya en «Acciones».
 */
@Component({
  selector: 'conc-acciones-de-fila',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatMenuModule, Icono],
  template: `
    @if (!soloMenu() && acciones().length <= 2) {
      @for (accion of acciones(); track accion.texto) {
        <button
          mat-button
          type="button"
          [disabled]="accion.deshabilitada"
          [class.destructiva]="accion.destructiva"
          (click)="accion.ejecutar()"
        >
          {{ accion.texto }}
        </button>
      }
    } @else if (enHoja()) {
      @if (soloMenu()) {
        <button mat-icon-button type="button" aria-haspopup="dialog" [attr.aria-label]="titulo()" (click)="abrirHoja()">
          <conc-icono nombre="mas-opciones" />
        </button>
      } @else {
        <button mat-button type="button" aria-haspopup="dialog" [attr.aria-label]="titulo()" (click)="abrirHoja()">
          <conc-icono nombre="mas-opciones" /> Acciones
        </button>
      }
    } @else {
      @if (soloMenu()) {
        <button
          mat-icon-button
          type="button"
          [matMenuTriggerFor]="menu"
          [attr.aria-label]="titulo()"
          (menuClosed)="alCerrarElMenu()"
        >
          <conc-icono nombre="mas-opciones" />
        </button>
      } @else {
        <button
          mat-button
          type="button"
          [matMenuTriggerFor]="menu"
          [attr.aria-label]="titulo()"
          (menuClosed)="alCerrarElMenu()"
        >
          <conc-icono nombre="mas-opciones" /> Acciones
        </button>
      }
      <mat-menu #menu="matMenu">
        @for (accion of acciones(); track accion.texto) {
          <button
            mat-menu-item
            type="button"
            [disabled]="accion.deshabilitada"
            [class.destructiva]="accion.destructiva"
            (click)="elegida = accion"
          >
            {{ accion.texto }}
          </button>
        }
      </mat-menu>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-1);
      /* Centrado en su celda: sobre la línea base del texto, la fila crecía 6 px (F24, AP-489) */
      vertical-align: middle;
    }
    .destructiva {
      color: var(--conc-peligro);
    }
  `,
})
export class AccionesDeFila {
  readonly acciones = input.required<AccionDeFila[]>();
  /** El nombre de la fila, para el lector de pantalla: «Acciones de cxc-diners-….csv». */
  readonly fila = input('la fila');
  /**
   * Las demás acciones de una fila que ya muestra una al lado (DESIGN.md, Tablas financieras, regla 6): siempre en el
   * menú o la hoja, aunque sea una sola, con un botón de icono que se llama «Más acciones de …».
   */
  readonly soloMenu = input(false);
  protected readonly titulo = computed(() => {
    const titulo = accionesDe(this.fila());
    return this.soloMenu() ? `Más ${titulo.charAt(0).toLowerCase()}${titulo.slice(1)}` : titulo;
  });

  private readonly hoja = inject(MatBottomSheet);
  /** La opción elegida en el menú: se ejecuta al cerrarse, cuando el foco ya volvió a «Acciones». */
  protected elegida: AccionDeFila | null = null;
  protected readonly enHoja = toSignal(
    inject(BreakpointObserver)
      .observe(ACCIONES_EN_HOJA)
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );

  /**
   * Como la hoja, el menú ejecuta la acción al cerrarse (F2 de la fase 04, AP-476): el disparador emite `menuClosed` con
   * el foco ya de vuelta en él, así que una ventana que abra la acción lo guarda como origen y lo devuelve al cerrarse. Si
   * se ejecutara en el clic, el origen sería la opción del menú, que desaparece, y el foco caería al principio.
   */
  protected alCerrarElMenu(): void {
    const accion = this.elegida;
    this.elegida = null;
    accion?.ejecutar();
  }

  protected abrirHoja(): void {
    this.hoja.open<HojaDeAcciones, DatosDeLaHoja>(HojaDeAcciones, {
      data: { acciones: this.acciones(), titulo: this.titulo() },
      ariaLabel: this.titulo(),
      panelClass: 'hoja-de-acciones',
      // El foco lo pone la hoja en su primera opción que responde (no el contenedor ni «Cerrar»)
      autoFocus: false,
      restoreFocus: true,
    });
  }
}
