import { expect, test } from '@playwright/test';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Cruces por confirmar (rediseño, plan §7)', () => {
  test('CP-RNF070-13 cada cruce es una tarjeta con su nombre, y lo que no coincide se dice en texto, no solo en color', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    const cruce = page.getByRole('article', { name: 'Voucher 596700 · lote 884644' });
    await expect(cruce).toBeVisible();
    await expect(cruce.locator('.difiere')).toHaveCount(1);
    await expect(cruce.locator('.difiere')).toContainText('675728 (no coincide con el vale)');
    await expect(page.getByRole('group', { name: 'Estado de los cruces' }).getByRole('button', { name: /Por confirmar/ })).toContainText('2');
    await expect(cruce.getByRole('button', { name: 'Confirmar' })).toBeVisible();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-14 a 400 px los cruces no desplazan la página a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');
    await expect(page.locator('.cruce')).toHaveCount(2);

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
