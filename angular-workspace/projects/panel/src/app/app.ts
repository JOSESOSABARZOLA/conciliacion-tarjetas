import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Marco } from './core/marco/marco';
import { AvisoProvisional } from './shared/aviso-provisional/aviso-provisional';

/** La aplicación: el marco (CUI-01) con el aviso fijo de la prueba funcional y la pantalla de la ruta. */
@Component({
  imports: [RouterOutlet, Marco, AvisoProvisional],
  selector: 'conc-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {}
