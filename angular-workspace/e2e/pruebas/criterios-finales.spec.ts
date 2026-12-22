import { expect, Page, test } from '@playwright/test';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

/** El sufijo de todo título de pestaña (NAV-6). */
const APLICACION = ' · Conciliación de tarjetas';

/**
 * Que ni la página ni el contenido se desplacen a lo ancho con la ventana de ese ancho, una vez asentada la pantalla:
 * justo después de cambiar el tamaño, el menú y las cuadrículas aún se están recolocando.
 */
async function sinDesplazamiento(page: Page, ancho: number): Promise<void> {
  const desplazamiento = () =>
    page.evaluate(() => {
      const contenido = document.querySelector('mat-sidenav-content');
      return {
        pagina: document.documentElement.scrollWidth - document.documentElement.clientWidth,
        contenido: contenido ? contenido.scrollWidth - contenido.clientWidth : 0,
      };
    });
  await expect.poll(desplazamiento, { message: `nada se desplaza a lo ancho a ${ancho} px` }).toEqual({ pagina: 0, contenido: 0 });
}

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
 * - UXV-17 y WCAG 1.4.10: a 720 y a 320 px ni la página ni el contenido se desplazan a lo ancho (las tablas anchas, en
 *   su caja; UXQ-03, AP-431).
 */
test.describe('Criterios de aceptación del rediseño en todas las pantallas', () => {
  for (const pantalla of PANTALLAS) {
    test(`CP-RNF070-151 ${pantalla.nombre}: el primer título es el h1 y los niveles no saltan (UXQ-08; WCAG 1.3.1)`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: 1440, height: 900 });
      await conApiSintetica(page, pantalla.api());
      await page.goto(pantalla.ruta);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      await page.waitForLoadState('networkidle');

      const niveles = await page.evaluate(() =>
        Array.from(document.querySelectorAll<HTMLElement>('h1, h2, h3, h4, h5, h6'))
          .filter((titulo) => titulo.getClientRects().length > 0 || titulo.closest('.solo-lector') !== null)
          .map((titulo) => ({ nivel: Number(titulo.tagName[1]), texto: titulo.textContent?.trim().slice(0, 60) ?? '' })),
      );
      expect(niveles[0]?.nivel, JSON.stringify(niveles)).toBe(1);
      for (let i = 1; i < niveles.length; i++) {
        expect(niveles[i].nivel, `«${niveles[i].texto}» tras «${niveles[i - 1].texto}»`).toBeLessThanOrEqual(niveles[i - 1].nivel + 1);
      }
    });

    test(`CP-RNF070-140 ${pantalla.nombre}: foco al llegar, título de la pestaña y sin desplazamiento a 720 y 320 px`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: 720, height: 900 });
      await conApiSintetica(page, pantalla.api());
      await page.goto('/no-existe');
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

      await navegarDentro(page, pantalla.ruta);
      // El acceso lleva el foco al correo, lo único que hay que escribir (UXS-01). Una dirección que abre el rastro lo
      // lleva al rastro, que es lo pedido y, por debajo de 1280 px, un diálogo modal: el h1 queda detrás (UXQ-04, AP-431).
      // Las demás, a su título (UXK-13).
      const destino =
        pantalla.nombre === 'acceso'
          ? page.getByRole('textbox', { name: /correo/i })
          : pantalla.ruta.includes('rastro=')
            ? page.getByRole('dialog', { name: /^Rastro del error/ }).getByRole('button', { name: 'Cerrar el rastro' })
            : page.getByRole('heading', { level: 1 });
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
      await sinDesplazamiento(page, 720);
      await page.setViewportSize({ width: 320, height: 900 });
      await sinDesplazamiento(page, 320);
    });
  }
});
