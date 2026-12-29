import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, computed, input, linkedSignal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Corrida } from '../../core/api/contrato';
import { Copiable } from '../../shared/copiable/copiable';
import { Icono } from '../../shared/icono/icono';
import { enVales, EXCLUIDOS, TERMINOS_DE_LA_ECUACION } from '../../shared/estado/terminos-de-la-ecuacion';
import { CifraDelControl, Control } from '../../shared/control/control';
import { formatearImporte } from '../../shared/formato/formatos';

/**
 * El resultado de una corrida con su ecuación de control término a término (HU-024). Muestra lo que calculó el backend:
 * no suma ni resta nada (R-10). Con los términos y las palabras de General, y plegado mientras no se pida (M13).
 */
@Component({
  selector: 'conc-resultado-de-corrida',
  imports: [Control, Copiable, EtiquetaDeEstado, Icono, ImportePipe, RouterLink],
  templateUrl: './resultado-de-corrida.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    @use 'puntos-de-corte' as pc;

    :host {
      display: block;
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .titulo-seccion {
      margin: 0;
    }
    .plegable {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      min-height: 32px;
      padding: 0;
      border: 0;
      font: inherit;
      color: inherit;
      background: none;
      cursor: pointer;
    }
    .plegable:focus-visible {
      outline: 2px solid var(--conc-marca);
      outline-offset: 4px;
      border-radius: var(--conc-radio-pequeno);
    }
    .plegable conc-icono {
      transition: transform var(--conc-duracion-corta) var(--conc-curva);
    }
    .plegable[aria-expanded='true'] conc-icono {
      transform: rotate(90deg);
    }
    .resumen {
      margin: 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .no-cuadra {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-peligro);
    }
    .ver-en-el-corte {
      margin-left: auto;
      font-weight: var(--conc-peso-semi);
    }
    .sello {
      margin: var(--conc-espacio-1) 0 var(--conc-espacio-3);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    conc-control {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .cuerpo {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: var(--conc-espacio-4) var(--conc-espacio-8);
      align-items: start;
    }
    @include pc.desde(pc.$amplio) {
      .cuerpo {
        grid-template-columns: minmax(0, 3fr) minmax(16rem, 2fr);
      }
    }
    .datos {
      margin: 0;
    }
    .datos .importe {
      white-space: nowrap;
    }
    h3 {
      margin: var(--conc-espacio-5) 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    .avisos {
      margin: 0;
      padding-left: var(--conc-espacio-5);
      color: var(--conc-advertencia);
    }
    .insumos {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .insumos li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 var(--conc-espacio-4);
    }
    .archivo {
      overflow-wrap: anywhere;
    }
    .huella {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      font-size: var(--conc-tamano-ayuda);
    }
  `,
})
export class ResultadoDeCorrida {
  readonly corrida = input.required<Corrida>();

  /** El corte de la corrida, para llevar a sus cifras en General; nulo si no se sabe cuál es. */
  readonly corteId = input<number | null>(null);
  /** Si llega desplegada: cuando la persona pidió «Ver resultado». */
  readonly abierta = input(false);
  /** Vuelve a lo que pide `abierta` cada vez que llega una corrida. */
  protected readonly desplegada = linkedSignal({
    source: () => ({ corrida: this.corrida(), abierta: this.abierta() }),
    computation: ({ abierta }) => abierta,
  });
  protected readonly excluidos = EXCLUIDOS;

  protected readonly veredicto = computed(() =>
    this.corrida().resultados?.ecuacionOk ? 'La ecuación de control cuadra' : 'La ecuación de control no cuadra',
  );

  /** Lo declarado y la diferencia, con las palabras de General y las cifras del servidor (UXC-25, M13). */
  protected readonly cifras = computed<CifraDelControl[]>(() => {
    const resultados = this.corrida().resultados;
    if (!resultados) {
      return [];
    }
    const { totalMonto, totalRegistros, diferencia, ecuacionOk } = resultados;
    return [
      { etiqueta: 'Declarado por el liquidador', valor: formatearImporte(totalMonto), detalle: enVales(totalRegistros) },
      {
        etiqueta: 'Diferencia contra lo declarado',
        valor: formatearImporte(diferencia.monto),
        detalle: enVales(diferencia.conteo),
        destacada: !ecuacionOk,
      },
    ];
  });

  /** Los términos que son vales, en el orden de General. */
  protected readonly terminos = computed(() => {
    const resultados = this.corrida().resultados;
    return resultados
      ? TERMINOS_DE_LA_ECUACION.filter(([clave]) => clave !== 'excluidos').map(([clave, nombre]) => ({
          nombre,
          conteo: resultados[clave],
        }))
      : [];
  });
}
