import { expect, Page, test } from '@playwright/test';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

/** El sufijo de todo título de pestaña (NAV-6). */
const APLICACION = ' · Conciliación de tarjetas';

/**
 * Navega dentro de la aplicación, como el menú o un enlace: el router de Angular atiende el `popstate` y no se recarga
 * la página. Así se comprueba el foco al llegar, que no se mueve en la primera carga (UXK-13).
 */
async function navegarDentro(page: Page, ruta: string): Promise<void> {
  await page.evaluate((destino) => {
    history.pushState({}, '', destino);
    dispatchEvent(new PopStateEvent('popstate', { state: {} }));
  }, ruta);
}

/**
 * Comprobaciones finales del rediseño (UX-05, incremento 7) en cada pantalla, con sus datos sintéticos:
 * - UXV-14: al llegar desde otra pantalla, el foco está en el h1 y la pestaña lleva el título de NAV-6;
 * - UXV-17: a 720 px ni la página ni el contenido se desplazan a lo ancho (las tablas anchas, en su caja).
 */
test.describe('Criterios de aceptación del rediseño en todas las pantallas', () => {
  for (const pantalla of PANTALLAS) {
    test(`CP-RNF070-140 ${pantalla.nombre}: foco en el título, título de la pestaña y sin desplazamiento a 720 px`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: 720, height: 900 });
      await conApiSintetica(page, pantalla.api());
      await page.goto('/no-existe');
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

      await navegarDentro(page, pantalla.ruta);
      // El acceso lleva el foco al correo, lo único que hay que escribir (UXS-01); las demás, a su título (UXK-13)
      const destino =
        pantalla.nombre === 'acceso' ? page.getByRole('textbox', { name: /correo/i }) : page.getByRole('heading', { level: 1 });
      await expect(destino).toBeFocused();
      await page.waitForLoadState('networkidle');
      // NAV-6 nombra la pantalla («Resumen», «Detalle del vale»), que no siempre es el texto del h1
      const pestana = await page.title();
      expect(pestana.endsWith(APLICACION), pestana).toBe(true);
      expect(pestana.split(' · ')[0].trim().length, pestana).toBeGreaterThan(0);

      if (pantalla.antes) {
        await pantalla.antes(page);
        await page.waitForLoadState('networkidle');
      }
      const anchos = await page.evaluate(() => {
        const contenido = document.querySelector('mat-sidenav-content');
        return {
          pagina: document.documentElement.scrollWidth,
          contenido: contenido ? contenido.scrollWidth - contenido.clientWidth : 0,
        };
      });
      expect(anchos.pagina, 'la página a lo ancho').toBeLessThanOrEqual(720);
      expect(anchos.contenido, 'el contenido a lo ancho').toBeLessThanOrEqual(0);
    });
  }
});
