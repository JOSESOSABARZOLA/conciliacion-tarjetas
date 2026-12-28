import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Icono, NombreDeIcono } from '../icono/icono';

/** Los cinco papeles de estado del sistema de diseño (UX-02 01 §2.2). */
export type PapelDeAlerta = 'exito' | 'advertencia' | 'peligro' | 'informacion' | 'neutro';

/**
 * Cómo la oye el lector de pantalla: `estado` si aparece después de cargar la pantalla (un resultado), `alerta` si es un
 * error que bloquea, y `no` si ya estaba al cargar (una regla de la pantalla), que no se anuncia (UXC-09).
 */
export type AnuncioDeAlerta = 'no' | 'estado' | 'alerta';

const ICONO_DEL_PAPEL: Record<PapelDeAlerta, NombreDeIcono> = {
  exito: 'verificacion',
  advertencia: 'alerta',
  peligro: 'exclamacion',
  informacion: 'informacion',
  neutro: 'informacion',
};

/**
 * UXC-09: una alerta con su papel, su icono, su título y su texto, y una acción si la hay (UX-02 04; UX-03 01). El
 * color nunca es la única señal: lleva icono y texto. `pantalla` va bajo el encabezado y afecta a toda la pantalla;
 * `linea`, dentro de una sección; `franja`, a todo el ancho del marco (el aviso de datos sintéticos, DEC-059).
 */
@Component({
  selector: 'conc-alerta',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, MatButtonModule],
  template: `
    <div
      [class]="'alerta alerta--' + papel() + ' alerta--' + variante()"
      [attr.role]="rol()"
      [attr.aria-labelledby]="titulo() ? idDelTitulo : null"
    >
      <conc-icono class="icono-de-alerta" [nombre]="iconoVisible()" />
      <div class="cuerpo">
        @if (titulo(); as texto) {
          @switch (encabezado()) {
            @case (2) {
              <h2 class="titulo" [id]="idDelTitulo">{{ texto }}</h2>
            }
            @case (3) {
              <h3 class="titulo" [id]="idDelTitulo">{{ texto }}</h3>
            }
            @default {
              <p class="titulo" [id]="idDelTitulo">{{ texto }}</p>
            }
          }
        }
        <div class="texto"><ng-content /></div>
        <div class="accion"><ng-content select="[accion]" /></div>
      </div>
      @if (cerrable()) {
        <button mat-icon-button type="button" class="cerrar" [attr.aria-label]="'Cerrar el aviso' + (titulo() ? ': ' + titulo() : '')" (click)="cerrar.emit()">
          <conc-icono nombre="cerrar" />
        </button>
      }
    </div>
  `,
  styles: `
    .alerta {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-3);
      padding: var(--conc-espacio-3) var(--conc-espacio-4);
      border-left: var(--conc-acento-ancho) solid var(--conc-alerta-borde);
      border-radius: var(--conc-radio-control);
      color: var(--conc-alerta-texto);
      background: var(--conc-alerta-fondo);
    }
    .alerta--linea {
      padding: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .alerta--franja {
      align-items: center;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-1) var(--conc-espacio-8);
      border-left: 0;
      border-radius: 0;
      font: var(--conc-tipo-leyenda);
    }
    .alerta--exito {
      --conc-alerta-texto: var(--conc-exito);
      --conc-alerta-fondo: var(--conc-exito-contenedor);
      --conc-alerta-borde: var(--conc-barra-exito);
    }
    .alerta--advertencia {
      --conc-alerta-texto: var(--conc-advertencia);
      --conc-alerta-fondo: var(--conc-advertencia-contenedor);
      --conc-alerta-borde: var(--conc-barra-advertencia);
    }
    .alerta--peligro {
      --conc-alerta-texto: var(--conc-peligro);
      --conc-alerta-fondo: var(--conc-peligro-contenedor);
      --conc-alerta-borde: var(--conc-barra-peligro);
    }
    .alerta--informacion {
      --conc-alerta-texto: var(--conc-informacion);
      --conc-alerta-fondo: var(--conc-informacion-contenedor);
      --conc-alerta-borde: var(--conc-barra-informacion);
    }
    .alerta--neutro {
      --conc-alerta-texto: var(--conc-neutro);
      --conc-alerta-fondo: var(--conc-neutro-contenedor);
      --conc-alerta-borde: var(--conc-barra-neutro);
    }
    .icono-de-alerta {
      flex: none;
      margin-top: 1px;
    }
    .alerta--franja .icono-de-alerta {
      display: none;
    }
    .cuerpo {
      flex: 1;
      min-width: 0;
    }
    .titulo {
      margin: 0 0 var(--conc-espacio-1);
      font: inherit;
      font-weight: var(--conc-peso-semi);
    }
    .texto {
      overflow-wrap: anywhere;
    }
    .accion:empty {
      display: none;
    }
    .accion {
      margin-top: var(--conc-espacio-2);
    }
    .cerrar {
      flex: none;
      margin: calc(-1 * var(--conc-espacio-2)) calc(-1 * var(--conc-espacio-2)) calc(-1 * var(--conc-espacio-2)) 0;
      color: inherit;
    }
  `,
})
export class Alerta {
  private static siguiente = 0;
  readonly papel = input.required<PapelDeAlerta>();
  readonly titulo = input<string | null>(null);
  /** Otro icono que el de su papel: el candado de una pantalla de solo lectura. */
  readonly icono = input<NombreDeIcono | null>(null);
  readonly anunciar = input<AnuncioDeAlerta>('no');
  readonly variante = input<'pantalla' | 'linea' | 'franja'>('pantalla');
  /** Solo las informativas se cierran: una advertencia o un peligro se quitan cuando se resuelve la causa. */
  readonly cerrable = input(false);
  /** El título como encabezado (h2 o h3) cuando la alerta es una sección de la pantalla, como el resultado de una carga. */
  readonly encabezado = input<2 | 3 | null>(null);
  readonly cerrar = output<void>();

  protected readonly idDelTitulo = `alerta-${++Alerta.siguiente}`;
  protected readonly iconoVisible = computed(() => this.icono() ?? ICONO_DEL_PAPEL[this.papel()]);
  protected readonly rol = computed(() => ({ no: 'note', estado: 'status', alerta: 'alert' })[this.anunciar()]);
}
