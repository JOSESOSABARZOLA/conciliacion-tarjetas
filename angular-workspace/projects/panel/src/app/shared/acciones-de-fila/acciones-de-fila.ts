import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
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
  fila: string;
}

/** Por debajo de 720 px, las acciones van en una hoja inferior en lugar de un menú (M-06, AP-472). */
export const ACCIONES_EN_HOJA = hasta(PUNTOS_DE_CORTE.medio);

/**
 * La hoja inferior de «Acciones» en pantalla estrecha (DESIGN.md, Tablas financieras, regla 6): la lista de acciones de
 * la fila, a todo el ancho y al alcance del pulgar, con su título. No es una pieza aparte: solo la abre
 * `conc-acciones-de-fila`. Elegir una acción cierra la hoja y la ejecuta; el foco vuelve al botón que la abrió.
 */
@Component({
  selector: 'conc-hoja-de-acciones',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule],
  template: `
    <h2 class="titulo">Acciones de {{ datos.fila }}</h2>
    <div class="lista" role="group" [attr.aria-label]="'Acciones de ' + datos.fila">
      @for (accion of datos.acciones; track accion.texto) {
        <button
          mat-button
          type="button"
          [disabled]="accion.deshabilitada"
          [class.destructiva]="accion.destructiva"
          (click)="elegir(accion)"
        >
          {{ accion.texto }}
        </button>
      }
    </div>
  `,
  styles: `
    .titulo {
      margin: 0 0 var(--conc-espacio-2);
      font: var(--conc-tipo-ayuda);
      font-weight: var(--conc-peso-semi);
      color: var(--conc-texto-secundario);
    }
    .lista {
      display: flex;
      flex-direction: column;
    }
    .lista button {
      justify-content: flex-start;
      min-height: 48px;
    }
    .destructiva {
      color: var(--conc-peligro);
    }
  `,
})
export class HojaDeAcciones {
  protected readonly datos = inject<DatosDeLaHoja>(MAT_BOTTOM_SHEET_DATA);
  private readonly hoja = inject<MatBottomSheetRef<HojaDeAcciones>>(MatBottomSheetRef);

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
    @if (acciones().length <= 2) {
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
      <button mat-button type="button" aria-haspopup="dialog" [attr.aria-label]="'Acciones de ' + fila()" (click)="abrirHoja()">
        <conc-icono nombre="mas-opciones" /> Acciones
      </button>
    } @else {
      <button
        mat-button
        type="button"
        [matMenuTriggerFor]="menu"
        [attr.aria-label]="'Acciones de ' + fila()"
        (menuClosed)="alCerrarElMenu()"
      >
        <conc-icono nombre="mas-opciones" /> Acciones
      </button>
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
      data: { acciones: this.acciones(), fila: this.fila() },
      ariaLabel: `Acciones de ${this.fila()}`,
      panelClass: 'hoja-de-acciones',
      restoreFocus: true,
    });
  }
}
