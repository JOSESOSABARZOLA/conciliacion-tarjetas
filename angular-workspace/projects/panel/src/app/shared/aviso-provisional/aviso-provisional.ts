import { ChangeDetectionStrategy, Component } from '@angular/core';
import { Alerta } from '../alerta/alerta';

/**
 * El aviso fijo de la prueba funcional: datos sintéticos y formatos provisionales (DEC-059 p. 4), como franja (UXC-09).
 * En Advertencia, como pide DESIGN.md para la fija del marco (F22 de la fase 04, AP-476).
 */
@Component({
  selector: 'conc-aviso-provisional',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta],
  template: `<conc-alerta papel="advertencia" variante="franja"
    >Datos sintéticos y formatos provisionales: las cifras y los archivos de este panel no son definitivos.</conc-alerta
  >`,
})
export class AvisoProvisional {}
