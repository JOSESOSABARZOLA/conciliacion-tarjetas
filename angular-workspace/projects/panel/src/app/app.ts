import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatToolbarModule } from '@angular/material/toolbar';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AUDITAN, OPERAN } from './core/sesion/guardas';
import { Sesion } from './core/sesion/sesion';
import { AvisoProvisional } from './shared/aviso-provisional/aviso-provisional';

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatToolbarModule, MatButtonModule, AvisoProvisional],
  selector: 'conc-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly sesion = inject(Sesion);
  protected readonly operan = OPERAN;
  protected readonly auditan = AUDITAN;
  private readonly router = inject(Router);

  protected async salir(): Promise<void> {
    await this.sesion.cerrar();
    await this.router.navigateByUrl('/acceso');
  }
}
