import { expect, test } from '@playwright/test';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Errores (rediseño, plan §7)', () => {
  test('CP-RNF075-5 cada motivo muestra su cantidad y su importe tal como llegan del backend', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    const motivos = page.locator('.motivo');
    await expect(motivos).toHaveCount(2);
    await expect(motivos.nth(0)).toContainText('3 errores · USD 1.041,06');
    await expect(motivos.nth(1)).toContainText('1 error · USD 295,40');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-11 en pantalla ancha el rastro se abre al lado de la lista, recibe el foco y Esc lo cierra devolviendo el foco', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    const verRastro = page.getByRole('button', { name: 'Ver el rastro del error del voucher 916583' });
    await verRastro.click();
    const panel = page.getByRole('region', { name: 'Rastro del error: Sin registro contable' });
    await expect(panel).toBeVisible();
    await expect(panel).toBeFocused();
    await expect(panel).toContainText('LIQ-SINT-A-1117.XLS');
    await expect(page.getByRole('table', { name: /errores$/ })).toBeVisible();

    await page.keyboard.press('Escape');
    await expect(panel).toHaveCount(0);
    await expect(verRastro).toBeFocused();
  });

  test('CP-RNF070-12 a 400 px el rastro se abre encima, como diálogo, y la página no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    await page.getByRole('button', { name: 'Ver el rastro del error del voucher 916583' }).click();
    const dialogo = page.getByRole('dialog', { name: 'Rastro del error: Sin registro contable' });
    await expect(dialogo).toBeVisible();
    await expect(dialogo).toHaveAttribute('aria-modal', 'true');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
