import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Params, RouterLink } from '@angular/router';
import { Icono } from '../icono/icono';

/** Un paso está listo, es el actual o espera a los anteriores (AP-325): no hay pasos deshabilitados sin explicación. */
export type EstadoDePaso = 'hecho' | 'en-curso' | 'bloqueado';

/**
 * Un enlace de consulta del paso: a otra pantalla, o a una sección de esta con `fragmento`, que es el `id` del título
 * de esa sección (la vista se lleva hasta él y recibe el foco).
 */
export interface EnlaceDePaso {
  texto: string;
  ruta: string | readonly (string | number)[];
  parametros?: Params;
  fragmento?: string;
}

/** Un paso del proceso, con su estado y, si lo hay, un enlace para consultar su resultado. */
export interface Paso {
  titulo: string;
  /** El resultado del paso listo, «Paso actual» o la condición que habilita el bloqueado. */
  detalle?: string | null;
  estado: EstadoDePaso;
  /** Lo que dice el estado en texto, si no es el de siempre: «Lista» para una etapa. */
  textoDelEstado?: string;
  enlace?: EnlaceDePaso | null;
}

/** Lo que cada estado dice en texto: el icono y el color nunca van solos (RNF-070). */
export const TEXTO_DEL_PASO: Record<EstadoDePaso, string> = {
  hecho: 'Listo',
  'en-curso': 'Paso actual',
  bloqueado: 'Bloqueado',
};

/**
 * Lleva la vista a una sección de la misma pantalla y le pasa el foco, para que el teclado y el lector de pantalla
 * sigan al enlace. El destino lleva `tabindex="-1"`.
 */
export function mostrarLaSeccion(id: string): void {
  const destino = document.getElementById(id);
  if (destino) {
    destino.scrollIntoView({ block: 'start' });
    destino.focus({ preventScroll: true });
  }
}

/**
 * La franja de etapas de un proceso (rediseño, plan §6; AP-325), como las del corte: cada paso con su número, su
 * estado en icono y en texto, un detalle y, si lo hay, un enlace. El paso actual lleva `aria-current="step"`. Sin
 * borde propio: va dentro de la tarjeta de quien la usa. En una columna si no caben todos los pasos en fila.
 */
@Component({
  selector: 'conc-pasos',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, Icono],
  template: `
    <ol class="pasos">
      @for (paso of pasos(); track $index; let numero = $index) {
        <li [class]="'paso paso--' + paso.estado" [attr.aria-current]="paso.estado === 'en-curso' ? 'step' : null">
          <span class="marca" aria-hidden="true">
            @switch (paso.estado) {
              @case ('hecho') {
                <conc-icono nombre="verificacion" />
              }
              @case ('bloqueado') {
                <conc-icono nombre="candado" />
              }
              @default {
                {{ numero + 1 }}
              }
            }
          </span>
          <div class="textos">
            <p class="titulo">
              <span class="solo-lector">{{ paso.textoDelEstado ?? textoDelPaso[paso.estado] }}: </span>{{ numero + 1 }}. {{ paso.titulo }}
            </p>
            @if (paso.detalle) {
              <p class="detalle">{{ paso.detalle }}</p>
            }
            @if (paso.enlace; as enlace) {
              <a
                class="enlace"
                [routerLink]="enlace.ruta"
                [queryParams]="enlace.parametros"
                [fragment]="enlace.fragmento"
                (click)="enlace.fragmento && mostrar(enlace.fragmento)"
                >{{ enlace.texto }}</a
              >
            }
          </div>
        </li>
      }
    </ol>
  `,
  styles: `
    :host {
      display: block;
      container-type: inline-size;
    }
    .pasos {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .paso {
      display: flex;
      gap: var(--conc-espacio-3);
      align-items: flex-start;
      padding: var(--conc-espacio-4);
    }
    .paso + .paso {
      border-top: 1px solid var(--conc-separador);
    }
    /* Todos en fila cuando cada paso tiene al menos unos 11 rem de ancho. */
    @container (min-width: 46rem) {
      .pasos {
        grid-template-columns: none;
        grid-auto-flow: column;
        grid-auto-columns: minmax(0, 1fr);
      }
      .paso + .paso {
        border-top: 0;
        border-left: 1px solid var(--conc-separador);
      }
    }
    .paso--en-curso {
      background: var(--conc-marca-tenue);
      box-shadow: inset 0 -3px 0 var(--conc-marca);
    }
    .marca {
      display: inline-grid;
      place-items: center;
      width: 28px;
      height: 28px;
      flex: none;
      border-radius: 50%;
      font-size: var(--conc-tamano-ayuda);
      font-weight: var(--conc-peso-fuerte);
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
    .paso--hecho .marca {
      color: var(--conc-superficie);
      background: var(--conc-barra-exito);
    }
    .paso--en-curso .marca {
      color: var(--conc-superficie);
      background: var(--conc-marca);
    }
    .textos {
      min-width: 0;
    }
    .titulo {
      margin: var(--conc-espacio-1) 0 0;
      font-weight: var(--conc-peso-semi);
    }
    .paso--bloqueado .titulo {
      color: var(--conc-texto-secundario);
    }
    .detalle {
      margin: var(--conc-espacio-1) 0 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
    .paso--en-curso .detalle {
      font-weight: var(--conc-peso-dato);
      color: var(--conc-marca-intenso);
    }
    .enlace {
      font-size: var(--conc-tamano-ayuda);
      font-weight: var(--conc-peso-semi);
    }
  `,
})
export class Pasos {
  readonly pasos = input.required<readonly Paso[]>();
  protected readonly textoDelPaso = TEXTO_DEL_PASO;
  protected readonly mostrar = mostrarLaSeccion;
}
