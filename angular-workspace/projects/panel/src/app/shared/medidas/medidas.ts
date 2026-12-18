/**
 * Las medidas del sistema de diseño que necesita TypeScript (UX-02 01 §7 y 04 UXC-10; UXD-15). Los puntos de corte son
 * los mismos de `estilos/_puntos-de-corte.scss`: si cambia uno, cambian los dos.
 */
export const PUNTOS_DE_CORTE = { medio: 720, amplio: 1024, escritorio: 1280 } as const;

/** La consulta de medios para «por debajo de» un punto de corte, 0,02 px antes para no solapar con «desde». */
export function hasta(punto: number): string {
  return `(max-width: ${punto - 0.02}px)`;
}

/** Los tres anchos de diálogo: confirmación, formulario corto y comparación. */
export const ANCHO_DE_DIALOGO = { pequeno: '32rem', mediano: '40rem', grande: '60rem' } as const;
