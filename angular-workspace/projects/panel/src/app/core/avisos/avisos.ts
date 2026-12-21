import { inject, Injectable } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';

/** Cuántos milisegundos queda visible un aviso: lo justo para leer una frase. */
const DURACION = 6000;

/**
 * CUI-31: el aviso breve que confirma que una acción terminó bien. Los errores no van aquí (CUI-11). Abajo a la derecha;
 * por debajo de 720 px, abajo al centro (DESIGN.md, Aviso breve; F3-2, AP-474).
 *
 * Solo tras una acción de la persona, nunca por el cambio de estado de un proceso que no está mirando (UXM-15): el fin
 * de una corrida o de un reproceso cambia su línea de estado en la pantalla, sin aviso emergente. Comprobado en F3-4.
 */
@Injectable({ providedIn: 'root' })
export class Avisos {
  private readonly barra = inject(MatSnackBar);

  exito(texto: string): void {
    this.barra.open(texto, 'Cerrar', {
      duration: DURACION,
      politeness: 'polite',
      horizontalPosition: esEstrecha() ? 'center' : 'end',
      verticalPosition: 'bottom',
    });
  }
}

function esEstrecha(): boolean {
  return typeof matchMedia === 'function' && matchMedia(hasta(PUNTOS_DE_CORTE.medio)).matches;
}
