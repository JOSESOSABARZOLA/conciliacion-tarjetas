import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono, NombreDeIcono } from '../../shared/icono/icono';

type Avance = 'hecho' | 'pendiente' | 'fallido' | 'anulado';

interface PasoDelCiclo {
  etiqueta: string;
  avance: Avance;
  ultimo: boolean;
}

/** El ciclo feliz de EST-07: el archivo se genera, se entrega al ERP y el ERP lo contabiliza. */
const PASOS = [
  ['GENERADA', 'Generado'],
  ['DEPOSITADA', 'Entregado al ERP'],
  ['CONTABILIZADA', 'Contabilizado'],
] as const;

const ICONO: Record<Avance, NombreDeIcono> = {
  hecho: 'verificacion',
  pendiente: 'punto',
  fallido: 'cruz',
  anulado: 'punto',
};

const PARA_EL_LECTOR: Record<Avance, string> = {
  hecho: 'Hecho:',
  pendiente: 'Pendiente:',
  fallido: 'Falló:',
  anulado: 'Anulado:',
};

/**
 * Por dónde va un archivo para el ERP en su ciclo (EST-07, AP-240). Un rechazo del ERP llega después de entregarlo;
 * un archivo anulado deja de contar, así que su ciclo se muestra apagado.
 */
@Component({
  selector: 'conc-ciclo-de-exportacion',
  imports: [Icono],
  template: `
    <ol class="ciclo" aria-label="Ciclo del archivo">
      @for (paso of pasos(); track paso.etiqueta) {
        <li [class]="paso.avance" [attr.aria-current]="paso.ultimo ? 'step' : null">
          <conc-icono [nombre]="icono[paso.avance]" />
          <span class="solo-lector">{{ paraElLector[paso.avance] }}</span>
          {{ paso.etiqueta }}
        </li>
      }
    </ol>
  `,
  styles: `
    .ciclo {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
      margin: 0;
      padding: 0;
      list-style: none;
      font: var(--conc-tipo-cuerpo);
      font-weight: var(--conc-peso-dato);
    }
    li {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
    }
    li:not(:last-child)::after {
      content: '';
      width: 1.5rem;
      height: 2px;
      margin-left: var(--conc-espacio-1);
      background: var(--conc-borde-control);
    }
    .hecho conc-icono {
      color: var(--conc-marca);
    }
    .pendiente,
    .anulado {
      color: var(--conc-texto-secundario);
    }
    .anulado {
      text-decoration: line-through;
    }
    .fallido {
      color: var(--conc-peligro);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CicloDeExportacion {
  readonly estado = input.required<string>();

  protected readonly icono = ICONO;
  protected readonly paraElLector = PARA_EL_LECTOR;

  protected readonly pasos = computed<PasoDelCiclo[]>(() => {
    const estado = this.estado();
    if (estado === 'ANULADA') {
      return PASOS.map(([, etiqueta]) => ({ etiqueta, avance: 'anulado', ultimo: false }));
    }
    if (estado === 'FALLIDA') {
      return [
        { etiqueta: 'Generado', avance: 'hecho', ultimo: false },
        { etiqueta: 'Entregado al ERP', avance: 'hecho', ultimo: false },
        { etiqueta: 'Rechazado por el ERP', avance: 'fallido', ultimo: true },
      ];
    }
    const alcanzado = PASOS.findIndex(([codigo]) => codigo === estado);
    return PASOS.map(([, etiqueta], indice) => ({
      etiqueta,
      avance: indice <= alcanzado ? 'hecho' : 'pendiente',
      ultimo: indice === alcanzado,
    }));
  });
}
