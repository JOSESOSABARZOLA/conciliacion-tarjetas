/**
 * Volver a la pantalla en que se estaba después de entrar (NAV-5; UXA-05): las guardas y el interceptor de la sesión
 * vencida llevan al acceso con la dirección en `returnUrl`, y el acceso vuelve a ella.
 */
export const PARAMETRO_VUELTA = 'returnUrl';

/** Con `motivo=sesion-vencida`, el acceso dice que la sesión venció. */
export const PARAMETRO_MOTIVO = 'motivo';
export const SESION_VENCIDA = 'sesion-vencida';

/** El largo máximo que se acepta: una dirección del panel, con sus filtros, cabe de sobra. */
const LARGO_MAXIMO = 2000;

/**
 * La dirección a la que se puede volver, o `null`. Llega en la dirección, así que es un dato no confiable (DEC-014): solo
 * se acepta un camino interno del panel, que empiece por una sola barra, sin esquema, sin barras invertidas ni
 * caracteres de control, y que no sea el propio acceso.
 */
export function vueltaSegura(valor: string | null | undefined): string | null {
  if (!valor || valor.length > LARGO_MAXIMO) {
    return null;
  }
  if (!valor.startsWith('/') || valor.startsWith('//') || /[\\\u0000-\u001f\u007f]/.test(valor)) {
    return null;
  }
  const camino = valor.split(/[?#]/)[0];
  if (camino.includes(':') || camino === '/acceso' || camino.startsWith('/acceso/')) {
    return null;
  }
  return valor;
}
