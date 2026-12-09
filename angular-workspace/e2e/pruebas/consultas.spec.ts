import { expect, test } from '@playwright/test';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Exportables, histórico y reglas (rediseño, plan §7)', () => {
  test('CP-RNF075-12 exportables e histórico muestran lo que llega del backend, sin contar nada', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/cortes/7/exportables');
    const exportables = page.getByRole('region', { name: 'Historial del liquidador' }).locator('tbody tr');
    await expect(exportables).toHaveCount(2);
    await expect(exportables.first()).toContainText('19');

    await page.goto('/historico');
    const historico = page.locator('tbody tr');
    await expect(historico).toHaveCount(4);
    await expect(historico.first()).toContainText('Reproceso de errores: 19 vales, cuadra');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-24 en las reglas, el liquidador se elige con botones y las diferencias se leen en una tabla', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/bank-packs/1');

    const liquidadores = page.getByRole('group', { name: 'Liquidador' });
    await expect(liquidadores.getByRole('button', { name: 'Liquidador A' })).toHaveAttribute('aria-pressed', 'true');
    await expect(liquidadores.getByRole('button', { name: 'Pack común' })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Versión 0.20.0 · vigente' })).toBeVisible();

    await page.getByRole('button', { name: 'Ver diferencias' }).click();
    const diferencias = page.getByRole('region', { name: /Diferencias de 0.19.0 a 0.20.0/ });
    await expect(diferencias.locator('tbody tr')).toHaveCount(1);
    await expect(diferencias).toContainText('matching.yaml');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-25 a 400 px exportables, histórico y reglas no se desplazan a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLasConsultas());
    for (const ruta of ['/cortes/7/exportables', '/historico', '/bank-packs/1']) {
      await page.goto(ruta);
      await expect(page.locator('tbody tr').first()).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth), ruta).toBeLessThanOrEqual(400);
    }
  });
});
