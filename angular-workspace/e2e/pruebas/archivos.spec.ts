import { expect, test } from '@playwright/test';
import { apiDeLosArchivos } from '../datos/archivos-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Carga y archivos recibidos (rediseño, plan §7)', () => {
  test('CP-RNF075-8 la lista muestra las cifras de cada archivo tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosArchivos());
    await page.goto('/ingesta');

    const filas = page.locator('tbody tr');
    await expect(filas).toHaveCount(5);
    await expect(filas.nth(0)).toContainText('USD 9.876,54');
    await expect(filas.nth(1)).toContainText('ERP (pack común)');
    await expect(filas.nth(1)).toContainText('USD 48.210,33');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-16 el detalle de un archivo se abre junto a la lista, Esc lo cierra y el foco vuelve a la fila', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosArchivos());
    await page.goto('/ingesta');

    const ver = page.getByRole('button', { name: 'Ver el detalle de liquidacion-liq-a-sintetica.xlsx' });
    await ver.click();
    const panel = page.getByRole('region', { name: 'liquidacion-liq-a-sintetica.xlsx' });
    await expect(panel).toBeVisible();
    await expect(panel).toContainText('Hay datos en una columna sin título en la cabecera');
    await expect(page.locator('tbody tr.elegida')).toContainText('liquidacion-liq-a-sintetica.xlsx');

    await page.keyboard.press('Escape');
    await expect(panel).toBeHidden();
    await expect(ver).toBeFocused();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-17 a 400 px la carga y la lista no se desplazan a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosArchivos());
    for (const ruta of ['/carga', '/ingesta']) {
      await page.goto(ruta);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      const ancho = await page.evaluate(() => document.documentElement.scrollWidth);
      expect(ancho, ruta).toBeLessThanOrEqual(400);
    }
  });
});
