import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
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
 * un archivo anulado deja de contar, así que su ciclo se muestra apagado. En vertical, un paso por línea (UXI-26).
 */
@Component({
  selector: 'conc-ciclo-de-exportacion',
  imports: [FechaHoraPipe, Icono],
  template: `
    <ol class="ciclo" aria-label="Ciclo del archivo">
      @for (paso of pasos(); track paso.etiqueta) {
        <li [class]="paso.avance" [attr.aria-current]="paso.ultimo ? 'step' : null">
          <span class="marcador"><conc-icono [nombre]="icono[paso.avance]" /></span>
          <span>
            <span class="solo-lector">{{ paraElLector[paso.avance] }}</span>
            {{ paso.etiqueta }}
            @if (cuando(paso); as fecha) {
              <span class="cuando">{{ fecha | fechaHora }}</span>
            }
          </span>
        </li>
      }
    </ol>
  `,
  styles: `
    .ciclo {
      margin: 0;
      padding: 0;
      list-style: none;
      font: var(--conc-tipo-cuerpo);
      font-weight: var(--conc-peso-dato);
    }
    li {
      position: relative;
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    li:not(:last-child) {
      padding-bottom: var(--conc-espacio-3);
    }
    /* La línea que une un paso con el siguiente, de marcador a marcador */
    li:not(:last-child)::before {
      content: '';
      position: absolute;
      top: var(--conc-espacio-6);
      bottom: 0;
      left: calc(var(--conc-espacio-3) - var(--conc-borde-ancho));
      width: calc(2 * var(--conc-borde-ancho));
      background: var(--conc-borde-control);
    }
    .marcador {
      display: grid;
      flex: none;
      place-items: center;
      width: var(--conc-espacio-6);
      height: var(--conc-espacio-6);
    }
    .hecho .marcador {
      color: var(--conc-marca);
    }
    .cuando {
      margin-left: var(--conc-espacio-1);
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    [aria-current] {
      font-weight: var(--conc-peso-semi);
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
  /** Cuándo se generó y cuándo lo contabilizó el ERP; de la entrega, el contrato no trae la fecha. */
  readonly generadaAt = input<string | null>(null);
  readonly contabilizadoAt = input<string | null>(null);

  protected readonly icono = ICONO;
  protected readonly paraElLector = PARA_EL_LECTOR;

  protected cuando(paso: PasoDelCiclo): string | null {
    if (paso.etiqueta === 'Generado') {
      return this.generadaAt();
    }
    return paso.etiqueta === 'Contabilizado' && paso.avance === 'hecho' ? this.contabilizadoAt() : null;
  }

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
