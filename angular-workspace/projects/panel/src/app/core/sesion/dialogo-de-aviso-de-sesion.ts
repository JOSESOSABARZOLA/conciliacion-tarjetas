import { ChangeDetectionStrategy, Component, computed, inject, Injector, Signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { configuracionDeDialogo } from '../../shared/dialogo/abrir-dialogo';
import { Dialogo } from '../../shared/dialogo/dialogo';

/** Lo que eligió la persona, o por qué se cerró el aviso sin que eligiera. */
export type RespuestaDelAviso = 'seguir' | 'cerrar' | 'renovada' | 'vencida';

/** El párrafo que describe el aviso (`aria-describedby`). */
export const DESCRIPCION_DEL_AVISO = 'aviso-de-sesion-descripcion';

export interface DatosDelAviso {
  /** Lo que queda, en milisegundos; baja cada segundo. */
  restante: Signal<number>;
  /** Lo que quedaba al abrir: es lo que lee el lector de pantalla con el aviso. */
  alAbrir: number;
}

/**
 * UXC-32: el aviso de que la sesión está por cerrarse. Es un `alertdialog`: el lector de pantalla lee el título y la
 * descripción al abrir, y el foco va a «Seguir trabajando». El reloj a la vista no se anuncia cada segundo.
 */
@Component({
  selector: 'conc-dialogo-de-aviso-de-sesion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Dialogo, MatDialogModule, MatButtonModule],
  template: `
    <conc-dialogo #marco titulo="Su sesión está por cerrarse">
      <p [id]="DESCRIPCION">
        Por seguridad, la sesión se cierra tras 30 minutos sin actividad. Se cerrará en {{ alAbrir }} si no sigue
        trabajando.
      </p>
      <p class="reloj">Tiempo restante: <strong>{{ reloj() }}</strong></p>
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" [mat-dialog-close]="'cerrar'">Cerrar sesión</button>
        <button mat-flat-button type="button" class="seguir" cdkFocusInitial [mat-dialog-close]="'seguir'">Seguir trabajando</button>
      </ng-container>
    </conc-dialogo>
  `,
  styles: `
    .reloj strong {
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class DialogoDeAvisoDeSesion {
  protected readonly DESCRIPCION = DESCRIPCION_DEL_AVISO;
  private readonly datos = inject<DatosDelAviso>(MAT_DIALOG_DATA);

  protected readonly alAbrir = enPalabras(this.datos.alAbrir);
  protected readonly reloj = computed(() => enReloj(this.datos.restante()));
}

/** «2 minutos», «1 minuto», «45 segundos»: redondeado hacia arriba, que es lo que queda como mucho. */
export function enPalabras(ms: number): string {
  const segundos = Math.max(0, Math.ceil(ms / 1000));
  if (segundos >= 60) {
    const minutos = Math.ceil(segundos / 60);
    return minutos === 1 ? '1 minuto' : `${minutos} minutos`;
  }
  return segundos === 1 ? '1 segundo' : `${segundos} segundos`;
}

/** «1:59»: minutos y segundos. */
export function enReloj(ms: number): string {
  const segundos = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(segundos / 60)}:${String(segundos % 60).padStart(2, '0')}`;
}

/** Abre el aviso: lo llama el servicio del aviso de sesión al cargar este archivo bajo demanda. */
export function abrirAvisoDeSesion(injector: Injector, datos: DatosDelAviso): MatDialogRef<DialogoDeAvisoDeSesion, RespuestaDelAviso> {
  // Es el único modal que puede aparecer sobre otro: avisa de algo del sistema, no de una acción de la persona.
  return injector.get(MatDialog).open<DialogoDeAvisoDeSesion, DatosDelAviso, RespuestaDelAviso>(DialogoDeAvisoDeSesion, {
    ...configuracionDeDialogo('pequeno', datos),
    role: 'alertdialog',
    ariaDescribedBy: DESCRIPCION_DEL_AVISO,
  });
}
