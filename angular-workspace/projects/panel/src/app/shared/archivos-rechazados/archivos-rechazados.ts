import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { ArchivoRechazado } from '../../core/api/contrato';
import { Alerta } from '../alerta/alerta';

/**
 * Los archivos rechazados de una entrega o de un corte, en rojo y con su motivo (AP-407): una entrega se acepta con uno
 * solo de sus archivos válido, y sin este aviso los demás faltarían sin que nadie lo notara.
 */
@Component({
  selector: 'conc-archivos-rechazados',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta, RouterLink],
  template: `
    <conc-alerta papel="peligro" anunciar="alerta" [titulo]="titulo()">
      <ul>
        @for (archivo of archivos(); track archivo.id) {
          <li>
            <span class="mono">{{ archivo.nombre }}</span> (archivo {{ archivo.id }})
            <span class="motivo">{{ archivo.motivo }}</span>
          </li>
        }
      </ul>
      <p>
        <strong>Qué hacer:</strong> anule cada archivo rechazado en
        <a routerLink="/ingesta">Archivos recibidos</a> y cargue el corregido. Si no lo va a usar, anúlelo y este aviso
        desaparece del corte.
      </p>
    </conc-alerta>
  `,
  styles: `
    p {
      margin: 0;
    }
    ul {
      margin: 0 0 var(--conc-espacio-2);
      padding-left: var(--conc-espacio-5);
    }
    li {
      overflow-wrap: anywhere;
    }
    .motivo {
      display: block;
    }
    a {
      color: inherit;
    }
  `,
})
export class ArchivosRechazados {
  readonly titulo = input.required<string>();
  readonly archivos = input.required<ArchivoRechazado[]>();
}
