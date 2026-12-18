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
      padding: 6px 32px;
      background: var(--conc-informacion-contenedor);
      color: var(--conc-informacion);
      font-size: 0.75rem;
      line-height: 1rem;
    }
  `,
})
export class AvisoProvisional {}
