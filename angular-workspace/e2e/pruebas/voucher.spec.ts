import { expect, test } from '@playwright/test';
import { apiDelVoucher501 } from '../datos/voucher-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Detalle del voucher (rediseño, plan §7)', () => {
  test('CP-RNF075-6 la franja y la comparación muestran los datos del backend tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelVoucher501());
    await page.goto('/cortes/7/vouchers/501');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Vale 979018');
    const franja = page.locator('dl.franja');
    await expect(franja).toContainText('USD 377,70');
    const cruce = page.getByRole('region', { name: 'El vale frente a su cuenta por cobrar' });
    await expect(cruce).toContainText('AS-SINT-00018');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-15 a 400 px el detalle del voucher no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDelVoucher501());
    await page.goto('/cortes/7/vouchers/501');
    await expect(page.locator('dl.franja')).toBeVisible();

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
