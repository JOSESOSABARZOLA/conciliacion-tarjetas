import { DOCUMENT, inject, Injectable, Signal, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Progreso } from '../api/contrato';
import { CorridasApi } from '../api/corridas-api';

/** Cada 2 s con la pestaña a la vista y cada 10 s oculta (FRONTEND_COMPONENT_DESIGN §6.3, AP-057). */
export const SONDEO_VISIBLE_MS = 2000;
export const SONDEO_OCULTO_MS = 10000;

/** Lo que una pantalla lee del avance de una corrida. */
export interface Seguimiento {
  /** El último avance; `null` hasta que llega el primero. */
  readonly avance: Signal<Progreso | null>;
  /** El servidor no respondió la última vez: la corrida sigue en el servidor, no se supone que murió. */
  readonly sinConexion: Signal<boolean>;
  /** El avance final, cuando la corrida deja de estar en ejecución. */
  readonly final: Signal<Progreso | null>;
}

interface SeguimientoActivo extends Seguimiento {
  avance: ReturnType<typeof signal<Progreso | null>>;
  sinConexion: ReturnType<typeof signal<boolean>>;
  final: ReturnType<typeof signal<Progreso | null>>;
  pendiente: ReturnType<typeof setTimeout> | null;
}

/**
 * Una sola fuente del avance de las corridas (AP-057 §5.1 y §6.3; UX-04 UXT-08): consulta `GET /corridas/{id}/progreso`
 * mientras la corrida está en ejecución y se detiene al terminar. El seguimiento vive en la aplicación, no en la
 * pantalla: salir y volver retoma el mismo, sin lanzar nada otra vez.
 */
@Injectable({ providedIn: 'root' })
export class ProgresoService {
  private readonly corridas = inject(CorridasApi);
  private readonly documento = inject(DOCUMENT);
  private readonly activos = new Map<number, SeguimientoActivo>();

  /** Empieza a seguir la corrida, o devuelve el seguimiento que ya estaba en marcha. */
  seguir(corridaId: number): Seguimiento {
    const activo = this.activos.get(corridaId);
    if (activo) {
      return activo;
    }
    const nuevo: SeguimientoActivo = {
      avance: signal(null),
      sinConexion: signal(false),
      final: signal(null),
      pendiente: null,
    };
    this.activos.set(corridaId, nuevo);
    void this.consultar(corridaId, nuevo);
    return nuevo;
  }

  /** Deja de consultar la corrida (por ejemplo, al cerrar la sesión). */
  detener(corridaId: number): void {
    const activo = this.activos.get(corridaId);
    if (activo?.pendiente) {
      clearTimeout(activo.pendiente);
    }
    this.activos.delete(corridaId);
  }

  private async consultar(corridaId: number, seguimiento: SeguimientoActivo): Promise<void> {
    seguimiento.pendiente = null;
    if (this.activos.get(corridaId) !== seguimiento) {
      return;
    }
    try {
      const avance = await firstValueFrom(this.corridas.progreso(corridaId));
      seguimiento.sinConexion.set(false);
      seguimiento.avance.set(avance);
      if (avance.estado !== 'EN_EJECUCION') {
        seguimiento.final.set(avance);
        this.activos.delete(corridaId);
        return;
      }
    } catch {
      seguimiento.sinConexion.set(true);
    }
    if (this.activos.get(corridaId) === seguimiento) {
      const espera = this.documento.visibilityState === 'hidden' ? SONDEO_OCULTO_MS : SONDEO_VISIBLE_MS;
      seguimiento.pendiente = setTimeout(() => void this.consultar(corridaId, seguimiento), espera);
    }
  }
}
