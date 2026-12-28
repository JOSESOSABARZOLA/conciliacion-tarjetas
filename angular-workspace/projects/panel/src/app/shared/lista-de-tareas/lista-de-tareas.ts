import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Params, RouterLink } from '@angular/router';
import { ImportePipe } from '../formato/importe-pipe';
import { Icono, NombreDeIcono } from '../icono/icono';

/** El papel de una tarea: decide el color de su icono, que nunca va solo. */
export type TonoDeTarea = 'peligro' | 'advertencia' | 'informacion' | 'neutro';

/** Una tarea pendiente, con las cifras del backend. */
export interface Tarea {
  icono: NombreDeIcono;
  tono: TonoDeTarea;
  /** Lo que el tono dice en texto, para el lector de pantalla: «Urgente», «Por revisar». */
  textoDelTono: string;
  titulo: string;
  contexto: string;
  /** Importe como texto del backend, o nulo si el contrato no lo trae (plan del rediseño §4, C1). */
  importe: string | null;
  accion: { texto: string; ruta: string | readonly (string | number)[]; parametros?: Params };
}

/**
 * Lo que requiere acción (rediseño, plan §6): una fila por tarea, con su icono, su título, su contexto, su importe si
 * lo hay y una sola acción. El orden es el del servidor.
 */
@Component({
  selector: 'conc-lista-de-tareas',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, MatButtonModule, Icono, ImportePipe],
  template: `
    <ul class="tareas">
      @for (tarea of tareas(); track $index) {
        <li class="tarea">
          <span [class]="'icono-de-tarea tono--' + tarea.tono"><conc-icono [nombre]="tarea.icono" /></span>
          <div class="textos">
            <p class="titulo"><span class="solo-lector">{{ tarea.textoDelTono }}: </span>{{ tarea.titulo }}</p>
            <p class="contexto">{{ tarea.contexto }}</p>
          </div>
          @if (tarea.importe !== null) {
            <span class="numero importe-de-tarea">{{ tarea.importe | importe }}</span>
          }
          <a mat-stroked-button [routerLink]="tarea.accion.ruta" [queryParams]="tarea.accion.parametros">
            {{ tarea.accion.texto }}
          </a>
        </li>
      }
    </ul>
  `,
  styles: `
    .tareas {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .tarea {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-3) var(--conc-espacio-4);
      padding: var(--conc-espacio-3) 0;
      border-bottom: 1px solid var(--conc-separador);
    }
    .tarea:last-child {
      border-bottom: 0;
    }
    .icono-de-tarea {
      display: inline-grid;
      place-items: center;
      width: 36px;
      height: 36px;
      border-radius: var(--conc-radio-control);
      flex: none;
    }
    .tono--peligro {
      color: var(--conc-peligro);
      background: var(--conc-peligro-contenedor);
    }
    .tono--advertencia {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .tono--informacion {
      color: var(--conc-informacion);
      background: var(--conc-informacion-contenedor);
    }
    .tono--neutro {
      color: var(--conc-neutro);
      background: var(--conc-neutro-contenedor);
    }
    .textos {
      flex: 1 1 14rem;
      min-width: 0;
    }
    .titulo {
      margin: 0;
      font-weight: var(--conc-peso-semi);
    }
    .contexto {
      margin: var(--conc-espacio-1) 0 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
    .importe-de-tarea {
      font-weight: var(--conc-peso-semi);
    }
  `,
})
export class ListaDeTareas {
  readonly tareas = input.required<readonly Tarea[]>();
}
