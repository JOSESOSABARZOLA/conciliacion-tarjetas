import { expect, test } from '@playwright/test';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { apiDeLaExportacion7 } from '../datos/exportacion-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

const DIFERENCIA = 'Lo acreditado menos el valor a pagar';

test.describe('Piezas base: letra, botones, tooltips y mensajes (fase 2 de las mejoras del panel)', () => {
  test('CP-RNF070-259 la ayuda de un término se abre con el puntero, con el teclado y al tocar, y Esc la cierra (N05)', async ({ browser }) => {
    for (const tactil of [false, true]) {
      const contexto = await browser.newContext({ hasTouch: tactil, viewport: { width: 1440, height: 900 } });
      const page = await contexto.newPage();
      await conApiSintetica(page, apiDelEstadoDeCuenta7());
      await page.goto('/cortes/7/estado-cuenta');
      const ayuda = page.getByRole('button', { name: 'Qué es la diferencia' });
      const tooltip = page.locator('mat-tooltip-component').filter({ hasText: DIFERENCIA });
      await expect(ayuda).toBeVisible();
      if (tactil) {
        await ayuda.tap();
        await expect(tooltip).toBeVisible();
      } else {
        await ayuda.hover();
        await expect(tooltip).toBeVisible();
        await page.keyboard.press('Escape');
        await expect(tooltip).toHaveCount(0);
        await page.mouse.move(0, 0);
        // Con el teclado: del término anterior a este
        await page.getByRole('button', { name: 'Qué es lo acreditado' }).focus();
        await page.keyboard.press('Tab');
        await expect(ayuda).toBeFocused();
        await expect(tooltip).toBeVisible();
      }
      await page.keyboard.press('Escape');
      await expect(tooltip).toHaveCount(0);
      const caja = await ayuda.boundingBox();
      expect(Math.min(caja!.width, caja!.height)).toBeGreaterThanOrEqual(24);
      await contexto.close();
    }
  });

  for (const pantalla of PANTALLAS) {
    test(`CP-RNF070-260 ${pantalla.nombre}: como mucho una acción rellena fuera de las ventanas, sin title y con nombre en cada botón (N03 y N05)`, async ({
      page,
    }) => {
      await conApiSintetica(page, pantalla.api());
      await page.goto(pantalla.ruta);
      await page.waitForLoadState('networkidle');
      if (pantalla.antes) {
        await pantalla.antes(page);
      }
      const visto = await page.evaluate(() => {
        const aLaVista = (nodo: Element) => nodo.getClientRects().length > 0;
        const fuera = (nodo: Element) => nodo.closest('conc-panel-lateral, mat-dialog-container') === null;
        return {
          rellenas: Array.from(document.querySelectorAll('.mat-mdc-unelevated-button'))
            .filter((nodo) => aLaVista(nodo) && fuera(nodo))
            .map((nodo) => nodo.textContent?.trim()),
          conTitle: Array.from(document.querySelectorAll('body [title]')).map((nodo) => nodo.outerHTML.slice(0, 120)),
          sinNombre: Array.from(document.querySelectorAll('button'))
            .filter((nodo) => aLaVista(nodo) && !nodo.textContent?.trim() && !nodo.getAttribute('aria-label'))
            .map((nodo) => nodo.outerHTML.slice(0, 120)),
        };
      });
      expect(visto.rellenas.length, JSON.stringify(visto.rellenas)).toBeLessThanOrEqual(1);
      expect(visto.conTitle).toEqual([]);
      expect(visto.sinNombre).toEqual([]);
    });
  }

  test('CP-RNF070-261 la letra es Inter, la sirve el propio panel y nada se pide a Internet (N01; DEC-062)', async ({ page, baseURL }) => {
    const pedidas: string[] = [];
    page.on('request', (peticion) => pedidas.push(peticion.url()));
    await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/cortes/7/erp');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await page.evaluate(() => document.fonts.ready);
    expect(await page.evaluate(() => Array.from(document.fonts).map((letra) => [letra.family.replace(/["']/g, ''), letra.status]))).toEqual([
      ['Inter Variable', 'loaded'],
    ]);
    await page.getByRole('button', { name: 'Generar un archivo nuevo' }).click();
    for (const selector of ['h1', '.mat-mdc-outlined-button', 'input', 'dd']) {
      const familia = await page.locator(selector).first().evaluate((nodo) => getComputedStyle(nodo).fontFamily);
      expect(familia, selector).toMatch(/^["']?Inter Variable/);
    }
    expect(pedidas.filter((url) => /^https?:/.test(url) && !url.startsWith(baseURL!))).toEqual([]);
  });

  test('CP-RNF070-257 el archivo listo y el rechazado, cada uno en su aviso con su acción, y siguen al recargar (N06)', async ({ page }) => {
    await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/cortes/7/erp');
    for (const vez of ['al entrar', 'al recargar']) {
      const listo = page.locator('.archivos-listos');
      await expect(listo, vez).toContainText('El archivo está listo: 5 líneas por USD 668,47');
      await expect(listo.getByRole('button', { name: /^Descargar/ })).toBeVisible();
      await expect(page.locator('.archivos-rechazados'), vez).toContainText('El ERP rechazó el archivo');
      await page.reload();
    }
    await page.locator('.archivos-rechazados').getByRole('button', { name: /^Anular el archivo/ }).click();
    await expect(page.getByRole('dialog', { name: /Anular el archivo/ })).toBeVisible();
  });
});
