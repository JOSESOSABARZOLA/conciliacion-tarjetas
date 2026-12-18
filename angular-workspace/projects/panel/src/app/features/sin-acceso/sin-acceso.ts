import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';

/** SCR-021: el rol no puede abrir la pantalla pedida. Los permisos se comprueban también en el servidor. */
@Component({
  selector: 'conc-sin-acceso',
  imports: [RouterLink, MatButtonModule],
  template: `
    <h1 class="encabezado">No tiene acceso a esta pantalla</h1>
    <p>Su rol no permite abrirla. Si cree que debería tener acceso, consulte al administrador del panel.</p>
    <a mat-flat-button routerLink="/dashboard">Ir al inicio</a>
  `,
})
export class SinAcceso {}
