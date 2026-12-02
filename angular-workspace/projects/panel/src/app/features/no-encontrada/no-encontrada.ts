import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';

/** SCR-022: la dirección no corresponde a ninguna pantalla del panel. */
@Component({
  selector: 'conc-no-encontrada',
  imports: [RouterLink, MatButtonModule],
  template: `
    <h1 class="encabezado">No encontramos esta página</h1>
    <p>La dirección no corresponde a ninguna pantalla del panel. Revisa el enlace o vuelve al inicio.</p>
    <a mat-flat-button routerLink="/dashboard">Ir al inicio</a>
  `,
})
export class NoEncontrada {}
