import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Corrida, Dinero } from '../../core/api/contrato';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';

interface Termino {
  clave: string;
  etiqueta: string;
  conteo: number;
  monto: Dinero;
}

/** Los términos de la ecuación de control, en el orden en que se muestran. */
const TERMINOS = [
  ['conciliadas', 'Conciliadas'],
  ['pendientesLegitimas', 'Pendientes legítimas'],
  ['esperandoBanco', 'Esperando al banco'],
  ['propuestasDebiles', 'Cruces débiles por confirmar'],
  ['erroresAbiertos', 'Errores abiertos'],
  ['sobrantes', 'Sobrantes'],
  ['excluidos', 'Excluidas'],
  ['rechazadas', 'Rechazadas'],
] as const;

/**
 * El balance de una corrida terminada (AP-240): cada término de la ecuación con su número de vales y su importe, tal
 * como los da el backend. La barra es decorativa y reparte el ancho por número de vales con `flex-grow`, sin calcular
 * nada; la lista de debajo dice lo mismo en texto.
 */
@Component({
  selector: 'conc-balance-de-la-corrida',
  imports: [ImportePipe, Icono],
  templateUrl: './balance-de-la-corrida.html',
  styleUrl: './balance-de-la-corrida.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BalanceDeLaCorrida {
  readonly corrida = input.required<Corrida>();

  /** El balance de una preparación es el de la etapa 1; el de las demás, el de la conciliación (AP-293). */
  protected readonly titulo = computed(() =>
    this.corrida().tipo === 'PREPARACION' ? 'Balance de la preparación' : 'Balance de la última conciliación',
  );

  protected readonly terminos = computed<Termino[]>(() => {
    const { resultados, montos } = this.corrida();
    if (resultados === null || montos === null) {
      return [];
    }
    return TERMINOS.map(([clave, etiqueta]) => ({
      clave,
      etiqueta,
      conteo: resultados[clave],
      monto: montos[clave],
    }));
  });
}
