import { expect, test } from '@playwright/test';
import { apiDeLosSobrantes, SOBRANTES_DEL_CORTE_7 } from '../datos/sobrantes-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Sobrantes (rediseño, plan §7)', () => {
  test('CP-RNF075-10 cada sobrante muestra su valor y su verificación tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');

    const filas = page.locator('tbody tr');
    await expect(filas).toHaveCount(3);
    await expect(filas.nth(0)).toContainText('458,93');
    // La moneda, en el encabezado (UXC-34)
    await expect(page.locator('thead')).toContainText('Valor (USD)');
    await expect(filas.nth(1)).toContainText('Revisar: hay una cuenta por cobrar candidata');
    await expect(filas.nth(2)).toContainText('DIA-000377');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-179 la dirección de antes de los sobrantes de un corte lleva a su pestaña, con sus parámetros (F16 de la crítica 2)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7&estado=REGISTRADO');

    await expect(page).toHaveURL(/\/cortes\/7\/sobrantes\?estado=REGISTRADO$/);
    await expect(
      page.getByRole('navigation', { name: 'Pantallas del corte' }).getByRole('link', { name: /^Sobrantes/ }),
    ).toHaveAttribute('aria-current', 'page');
    await expect(page.getByRole('combobox', { name: 'Estado' })).toContainText('Registrado');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-20 el estado se filtra con una lista y la barra de selección dice cuántos, sin sumar importes (C8)', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');

    await expect(page.getByRole('combobox', { name: 'Estado' })).toContainText('Todos los estados');
    await expect(page.getByRole('checkbox', { name: 'Elegir el sobrante 55' })).toBeDisabled();

    await page.getByRole('checkbox', { name: 'Elegir el sobrante 61' }).check();
    // La barra común de la selección, anunciada (UXC-07)
    const barra = page.getByRole('region', { name: 'Acciones sobre sobrantes elegidos' });
    await expect(barra).toContainText('1 elegido');
    await expect(barra).not.toContainText('USD');
  });

  test('CP-RNF070-254 a 1440 px la verificación se lee completa en dos líneas como mucho, sin crecer la fila (M18)', async ({ page }) => {
    const [primero, ...demas] = SOBRANTES_DEL_CORTE_7.content;
    // El texto más largo que arma la pantalla: las tres comprobaciones fallan
    const elPeor = { ...primero, id: 63, textoTransaccion: 'SOBRANTE LIQ 000123 LOTE 0007 2026-11-25 AUT A1B2C3', verificacion: { sinCruce: false, sinCuentaPorCobrar: false, sinPropuestaDebil: false } };
    await conApiSintetica(page, {
      ...apiDeLosSobrantes(),
      'GET /sobrantes': { ...SOBRANTES_DEL_CORTE_7, content: [primero, ...demas, elPeor], totalElements: 4 },
    });
    await page.goto('/cortes/7/sobrantes');
    await expect(page.locator('tbody tr')).toHaveCount(4);
    const acciones = await page.locator('thead .fija-al-final').boundingBox();
    for (const fila of await page.locator('tbody tr').all()) {
      const texto = fila.locator('.verificacion');
      const caja = await texto.boundingBox();
      expect(caja && caja.x + caja.width).toBeLessThanOrEqual(acciones!.x);
      expect(caja!.height).toBeLessThanOrEqual(37);
      expect((await fila.boundingBox())!.height).toBeLessThanOrEqual(41);
    }
  });

  test('CP-RNF070-21 a 400 px la pantalla no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');
    await expect(page.locator('tbody tr')).toHaveCount(3);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-RNF070-127 el estado elegido sobrevive a recargar la página, con el corte (UXD-24)', async ({ page }) => {
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');
    await page.getByRole('combobox', { name: 'Estado' }).click();
    await page.getByRole('option', { name: 'Registrado' }).click();
    await expect(page).toHaveURL(/estado=REGISTRADO/);
    // En la pestaña de su corte (F16 de la crítica 2): el corte va en la ruta
    await expect(page).toHaveURL(/\/cortes\/7\/sobrantes\?/);

    await page.reload();
    await expect(page.getByRole('combobox', { name: 'Estado' })).toContainText('Registrado');
  });

  test('CP-RNF070-128 a 400 px la primera columna queda fija al desplazar la tabla a lo ancho (UXS-11)', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosSobrantes());
    await page.goto('/sobrantes?corteId=7');
    const primera = page.locator('tbody tr').first().locator('td').first();
    await expect(primera).toBeVisible();
    const antes = (await primera.boundingBox())!.x;
    await page.locator('.caja-tabla').evaluate((caja) => caja.scrollBy({ left: 300 }));
    await expect.poll(async () => (await primera.boundingBox())!.x).toBe(antes);
    await expect(page.locator('tbody tr').first().locator('td').nth(2)).not.toBeInViewport({ ratio: 1 });
  });
});
