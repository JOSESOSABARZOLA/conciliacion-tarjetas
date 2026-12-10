import { CanDeactivateFn } from '@angular/router';

/** Una pantalla que, antes de dejarla, puede pedir que se confirme: por ejemplo, con una carga a medias (AP-320). */
export interface SalidaConfirmable {
  /** Si se puede salir ya, o la respuesta de la persona. */
  puedeSalir(): boolean | Promise<boolean>;
}

/** Pregunta a la pantalla antes de dejarla. Una pantalla sin nada a medias deja salir sin preguntar. */
export const confirmarSalida: CanDeactivateFn<SalidaConfirmable> = (pantalla) => pantalla.puedeSalir();
