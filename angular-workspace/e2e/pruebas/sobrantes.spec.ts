import { expect, test } from '@playwright/test';
import { apiDeLosSobrantes } from '../datos/sobrantes-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Sobrantes (rediseño, plan §7)', () => {
  test('CP-RNF075-10 cada sobrante muestra su valor y su verificación tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');

    const filas = page.locator('tbody tr');
    await expect(filas).toHaveCount(3);
    await expect(filas.nth(0)).toContainText('USD 458,93');
    await expect(filas.nth(1)).toContainText('Revisar: hay una cuenta por cobrar candidata');
    await expect(filas.nth(2)).toContainText('DIA-000377');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-20 el estado se filtra con botones y la barra de selección dice cuántos, sin sumar importes (C8)', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');

    const estados = page.getByRole('group', { name: 'Estado del sobrante' });
    await expect(estados.getByRole('button', { name: 'Todos' })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByRole('checkbox', { name: 'Elegir el sobrante 55' })).toBeDisabled();

    await page.getByRole('checkbox', { name: 'Elegir el sobrante 61' }).check();
    const barra = page.getByRole('toolbar', { name: 'Acciones sobre los sobrantes elegidos' });
    await expect(barra).toContainText('1 elegido');
    await expect(barra).not.toContainText('USD');
  });

  test('CP-RNF070-21 a 400 px la pantalla no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');
    await expect(page.locator('tbody tr')).toHaveCount(3);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
