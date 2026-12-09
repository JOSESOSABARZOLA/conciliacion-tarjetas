import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Params, RouterLink } from '@angular/router';
import { Icono } from '../icono/icono';

export type EstadoDePaso = 'hecho' | 'en-curso' | 'pendiente' | 'bloqueado';

/** Un paso del proceso, con su estado y, si lo hay, un enlace a lo que lo frena. */
export interface Paso {
  titulo: string;
  detalle?: string | null;
  estado: EstadoDePaso;
  /** Lo que dice el estado en texto, si no es el de siempre: «Lista» para una etapa. */
  textoDelEstado?: string;
  enlace?: { texto: string; ruta: string | readonly (string | number)[]; parametros?: Params } | null;
}

/** Lo que cada estado dice en texto: el icono y el color nunca van solos (RNF-070). */
export const TEXTO_DEL_PASO: Record<EstadoDePaso, string> = {
  hecho: 'Listo',
  'en-curso': 'En curso',
  pendiente: 'Pendiente',
  bloqueado: 'Bloqueado',
};

/**
 * La franja de etapas de un proceso (rediseño, plan §6), como las del corte: cada paso con su número, su estado en
 * icono y en texto, un detalle y, si lo hay, un enlace. El paso en curso lleva `aria-current="step"`.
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
              <a class="enlace" [routerLink]="enlace.ruta" [queryParams]="enlace.parametros">{{ enlace.texto }}</a>
            }
          </div>
        </li>
      }
    </ol>
  `,
  styles: `
    .pasos {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
      margin: 0;
      padding: 0;
      list-style: none;
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
    }
    .paso {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      padding: 16px;
      border-right: 1px solid var(--conc-separador);
    }
    .paso:last-child {
      border-right: 0;
    }
    .marca {
      display: inline-grid;
      place-items: center;
      width: 28px;
      height: 28px;
      flex: none;
      border-radius: 50%;
      font-size: 13px;
      font-weight: 700;
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
    .paso--hecho .marca {
      color: var(--conc-exito);
      background: var(--conc-exito-contenedor);
    }
    .paso--en-curso .marca {
      color: #ffffff;
      background: var(--conc-marca);
    }
    .paso--bloqueado .marca {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .textos {
      min-width: 0;
    }
    .titulo {
      margin: 2px 0 0;
      font-weight: 600;
    }
    .detalle {
      margin: 2px 0 0;
      font-size: 13px;
      line-height: 18px;
      color: var(--conc-texto-secundario);
    }
    .enlace {
      font-size: 13px;
      font-weight: 600;
    }
  `,
})
export class Pasos {
  readonly pasos = input.required<readonly Paso[]>();
  protected readonly textoDelPaso = TEXTO_DEL_PASO;
}
