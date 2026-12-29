import { computed, inject, Injectable, Signal, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CorteDetalle } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CortesConocidos } from '../../core/marco/cortes-conocidos';

/**
 * Si el corte de la pantalla está cerrado: entonces solo se consulta, porque el servidor rechaza cambiarlo (F46 del
 * cierre). Falso mientras no se sabe y fuera del espacio de un corte. Se llama al crear el componente.
 */
export function corteCerrado(): Signal<boolean> {
  const actual = inject(CorteActual, { optional: true });
  return computed(() => actual?.corte()?.estado === 'CERRADO');
}

/**
 * El corte abierto, compartido por las pestañas de su espacio (UX-04 02 §4; UXD-25): se pide una vez y una pestaña que
 * cambia algo lo vuelve a pedir, para que la línea del corte y los contadores de las pestañas digan lo de ahora. Vive con
 * la ruta del corte (`providers` de `cortes/:corteId`), no en toda la aplicación.
 */
@Injectable()
export class CorteActual {
  private readonly cortes = inject(CortesApi);
  private readonly conocidos = inject(CortesConocidos);
  private corteId: number | null = null;
  private pedido: Promise<CorteDetalle> | null = null;

  readonly corte = signal<CorteDetalle | null>(null);

  /** El corte de esta ruta; si es otro, olvida el anterior. */
  usar(corteId: number): void {
    if (this.corteId !== corteId) {
      this.corteId = corteId;
      this.corte.set(null);
      this.pedido = null;
      void this.recargar().catch(() => undefined);
    }
  }

  /** Lo vuelve a pedir. Dos pedidos a la vez comparten la misma respuesta. Si falla, lanza el error a quien lo pidió. */
  recargar(): Promise<CorteDetalle> {
    const corteId = this.corteId;
    if (corteId === null) {
      return Promise.reject(new Error('Sin corte'));
    }
    this.pedido ??= firstValueFrom(this.cortes.detalle(corteId)).finally(() => (this.pedido = null));
    const pedido = this.pedido;
    return pedido.then((corte) => {
      if (this.corteId === corteId) {
        this.corte.set(corte);
      }
      // Al prepararlo llegan las fechas de sus vales: el marco, las migas y el título las muestran (AP-444)
      this.conocidos.anotar(corte);
      return corte;
    });
  }
}
