import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { ArchivoRechazado } from '../../core/api/contrato';
import { Icono } from '../icono/icono';

/**
 * Los archivos rechazados de una entrega o de un corte, en rojo y con su motivo (AP-407): una entrega se acepta con uno
 * solo de sus archivos válido, y sin este aviso los demás faltarían sin que nadie lo notara.
 */
@Component({
  selector: 'conc-archivos-rechazados',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, RouterLink],
  template: `
    <div class="rechazados" role="alert">
      <p class="titulo"><conc-icono nombre="exclamacion" /> {{ titulo() }}</p>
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
    </div>
  `,
  styles: `
    .rechazados {
      padding: 12px 16px;
      border-left: 4px solid var(--mat-sys-error);
      border-radius: var(--conc-radio-pequeno);
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    p {
      margin: 0;
    }
    .titulo {
      display: flex;
      align-items: center;
      gap: 0.4rem;
      font-weight: 600;
    }
    ul {
      margin: 8px 0;
      padding-left: 20px;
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
