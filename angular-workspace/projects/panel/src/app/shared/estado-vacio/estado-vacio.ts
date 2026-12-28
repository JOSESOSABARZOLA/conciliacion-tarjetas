import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono, NombreDeIcono } from '../icono/icono';

/**
 * Por qué está vacío (CUI-24; iteración 2 del rediseño, `Vacios-v2`): no hay datos (`vacio`), no queda nada pendiente
 * (`exito`), los filtros activos no encuentran nada (`sin-resultados`) o el periodo elegido no tiene cortes
 * (`sin-periodo`). «Sin resultados» solo cuando hay algún filtro activo: sin filtros, la pantalla usa otro tipo.
 */
export type TipoDeVacio = 'vacio' | 'exito' | 'sin-resultados' | 'sin-periodo';

/** El icono de cada tipo: todos pensados para un estado vacío, ninguno de los de lista, como `punto`. */
export const ICONO_DEL_VACIO: Readonly<Record<TipoDeVacio, NombreDeIcono>> = {
  vacio: 'bandeja',
  exito: 'verificacion',
  'sin-resultados': 'lupa',
  'sin-periodo': 'calendario',
};

/** CUI-24: en lugar de una tabla en blanco, qué pasa, por qué y, si la hay, la acción que sigue (va como contenido). */
@Component({
  selector: 'conc-estado-vacio',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <div class="vacio" role="status">
      <span class="ico" [class]="'ico ico--' + tipo()"><conc-icono [nombre]="icono()" /></span>
      <p class="titulo">{{ mensaje() }}</p>
      @if (detalle()) {
        <p class="detalle">{{ detalle() }}</p>
      }
      <ng-content />
    </div>
  `,
  styles: `
    .vacio {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-8) var(--conc-espacio-4);
      text-align: center;
    }
    .ico {
      display: grid;
      place-items: center;
      width: 44px;
      height: 44px;
      border-radius: var(--conc-radio-tarjeta);
      font-size: var(--conc-tamano-seccion);
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
    .ico--exito {
      color: var(--conc-exito);
      background: var(--conc-exito-contenedor);
    }
    .ico--sin-periodo {
      color: var(--conc-marca-intenso);
      background: var(--conc-marca-suave);
    }
    .titulo {
      margin: 0;
      font-size: var(--conc-tamano-subtitulo);
      line-height: var(--conc-interlinea-subtitulo);
      font-weight: var(--conc-peso-semi);
      color: var(--conc-texto);
    }
    .detalle {
      margin: 0;
      max-width: 40ch;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
  `,
})
export class EstadoVacio {
  /** Qué pasa, en una frase: «No hay sobrantes». */
  readonly mensaje = input.required<string>();
  /** Por qué, o qué aparecería aquí: «Aparecen aquí los vales que…». En «sin resultados», los filtros activos. */
  readonly detalle = input<string | null>(null);
  readonly tipo = input<TipoDeVacio>('vacio');

  protected readonly icono = computed(() => ICONO_DEL_VACIO[this.tipo()]);
}

/** Los filtros activos en una línea para el vacío «sin resultados»: «Estado «Con error» · búsqueda «99999»». */
export function lineaDeFiltros(filtros: readonly string[]): string | null {
  if (filtros.length === 0) {
    return null;
  }
  const linea = filtros.join(' · ');
  return linea.charAt(0).toUpperCase() + linea.slice(1);
}
