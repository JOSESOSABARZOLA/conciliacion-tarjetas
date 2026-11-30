import { Component } from '@angular/core';

/** El aviso fijo de la prueba funcional: datos sintéticos y formatos provisionales (DEC-059 p. 4). */
@Component({
  selector: 'conc-aviso-provisional',
  template: `<p class="aviso" role="note">
    Datos sintéticos y formatos provisionales: las cifras y los archivos de este panel no son definitivos.
  </p>`,
  styles: `
    .aviso {
      margin: 0;
      padding: 0.5rem 1rem;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font: var(--mat-sys-label-large);
    }
  `,
})
export class AvisoProvisional {}
