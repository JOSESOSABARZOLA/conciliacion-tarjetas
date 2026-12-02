import { inject, Injectable } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

/** Cuántos milisegundos queda visible un aviso: lo justo para leer una frase. */
const DURACION = 6000;

/** CUI-31: el aviso breve en una esquina que confirma que una acción terminó bien. Los errores no van aquí (CUI-11). */
@Injectable({ providedIn: 'root' })
export class Avisos {
  private readonly barra = inject(MatSnackBar);

  exito(texto: string): void {
    this.barra.open(texto, 'Cerrar', {
      duration: DURACION,
      politeness: 'polite',
      horizontalPosition: 'end',
      verticalPosition: 'bottom',
    });
  }
}
