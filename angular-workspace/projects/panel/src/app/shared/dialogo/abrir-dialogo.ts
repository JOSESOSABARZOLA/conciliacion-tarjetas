import { ComponentType } from '@angular/cdk/portal';
import { MatDialog, MatDialogConfig } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { ANCHO_DE_DIALOGO, hasta, PUNTOS_DE_CORTE } from '../medidas/medidas';

/** Los tres tamaños de DESIGN.md: pequeño para confirmar, mediano para un formulario corto y grande para comparar. */
export type TamanoDeDialogo = keyof typeof ANCHO_DE_DIALOGO;

let siguiente = 0;

/** Si la pantalla está por debajo de 720 px, donde las ventanas van al ancho de la pantalla. */
function esEstrecha(): boolean {
  return typeof matchMedia === 'function' && matchMedia(hasta(PUNTOS_DE_CORTE.medio)).matches;
}

/** Si el sistema pide menos movimiento: la ventana aparece sin subir. */
function menosMovimiento(): boolean {
  return typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/**
 * La configuración común de una ventana modal (DESIGN.md, «Ventanas contextuales»; N-01, AP-472):
 * - el ancho de su tamaño, con un máximo del 90 % de la pantalla. Material limita por omisión a 560 px, que recortaba
 *   el mediano (40rem) y el grande (60rem);
 * - por debajo de 720 px, al ancho con 12 px de margen; el grande, a pantalla entera y sin radio;
 * - el alto, como mucho el de la pantalla menos 32 px por lado;
 * - entra subiendo 8 px en 200 ms (el desplazamiento lo pone el tema); sin movimiento si el sistema lo pide;
 * - el título enlazado por `aria-labelledby`: `conc-dialogo` lo pone con el id de la ventana, y `aria-modal="true"`, que
 *   el CDK deja en falso por omisión, como el panel encima (DESIGN.md, Ventanas · Semántica; F17, AP-476);
 * - `disableClose`: Esc y el velo los atiende `conc-dialogo`, que no cierra mientras guarda ni pierde lo escrito.
 */
export function configuracionDeDialogo<D>(tamano: TamanoDeDialogo, datos?: D, estrecha = esEstrecha()): MatDialogConfig<D> {
  const id = `conc-dialogo-${++siguiente}`;
  const comun: MatDialogConfig<D> = {
    id,
    ariaLabelledBy: `${id}-titulo`,
    ariaModal: true,
    data: datos,
    disableClose: true,
    autoFocus: 'dialog',
    restoreFocus: true,
    enterAnimationDuration: menosMovimiento() ? '0ms' : '200ms',
  };
  if (estrecha && tamano === 'grande') {
    return { ...comun, width: '100vw', maxWidth: '100vw', height: '100dvh', maxHeight: '100dvh', panelClass: 'dialogo-pantalla-entera' };
  }
  if (estrecha) {
    return { ...comun, width: 'calc(100vw - 24px)', maxWidth: 'calc(100vw - 24px)', maxHeight: 'calc(100dvh - 64px)' };
  }
  return { ...comun, width: ANCHO_DE_DIALOGO[tamano], maxWidth: '90vw', maxHeight: 'calc(100dvh - 64px)' };
}

/**
 * Abre una ventana modal y espera su respuesta: lo que devuelva al cerrarse, o `undefined` si se cerró sin elegir.
 * Nunca abre una sobre otra (DESIGN.md, «Sin ventanas anidadas»): si ya hay una abierta, no abre y devuelve
 * `undefined`, como si se hubiera cancelado.
 */
export async function abrirDialogo<C, D = unknown, R = unknown>(
  dialogo: MatDialog,
  componente: ComponentType<C>,
  tamano: TamanoDeDialogo,
  datos?: D,
): Promise<R | undefined> {
  if (dialogo.openDialogs.length > 0) {
    return undefined;
  }
  return firstValueFrom(dialogo.open<C, D, R>(componente, configuracionDeDialogo(tamano, datos)).afterClosed());
}
