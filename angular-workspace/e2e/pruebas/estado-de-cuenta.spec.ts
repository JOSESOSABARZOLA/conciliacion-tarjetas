import { expect, test } from '@playwright/test';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Estado de cuenta (rediseño, plan §7)', () => {
  test('CP-RNF075-4 el control y el semáforo muestran las cifras del backend, y una diferencia que no cuadra lo dice en texto', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');

    const control = page.getByRole('region', { name: 'Control del corte' });
    await expect(control.locator('conc-tarjeta-de-cifra .valor')).toHaveText([
      'USD 3.840,25',
      'USD 1.500,00',
      'USD -2.340,25',
    ]);
    await expect(control.locator('conc-tarjeta-de-cifra').nth(2)).toContainText('No cuadra');
    await expect(control).toContainText('1 crédito por USD 150,00');

    const semaforo = page.getByRole('group', { name: 'Filtrar las liquidaciones por semáforo' });
    await expect(semaforo.getByRole('button', { name: /Cuadra/ })).toContainText('2');
    await semaforo.getByRole('button', { name: /Falta el pago/ }).click();
    await expect(page.getByRole('table', { name: 'Liquidaciones del corte frente al estado de cuenta' }).locator('tbody tr')).toHaveCount(1);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-10 a 400 px el estado de cuenta no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    await expect(page.locator('conc-tarjeta-de-cifra')).toHaveCount(3);

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
