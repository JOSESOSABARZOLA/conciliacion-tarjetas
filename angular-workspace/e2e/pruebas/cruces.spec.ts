import { expect, test } from '@playwright/test';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Cruces por confirmar (rediseño, plan §7)', () => {
  test('CP-RNF070-13 cada cruce es una tarjeta con su nombre, y lo que no coincide se dice en texto, no solo en color', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    const cruce = page.getByRole('article', { name: 'Vale 596700 · USD 243,41' });
    await expect(cruce).toBeVisible();
    // Cerrado dice en qué no coincide; abierto, el comparador común con lo que no coincide primero (UXS-09)
    const desplegar = cruce.getByRole('button', { name: /por qué espera y la comparación/ });
    await expect(cruce.locator('.distinto')).toContainText('Autorización:');
    await expect(cruce.locator('.distinto')).toContainText('675728 en el ERP, no coincide');
    await expect(desplegar).toHaveAttribute('aria-expanded', 'false');
    await desplegar.click();
    await expect(desplegar).toHaveAttribute('aria-expanded', 'true');
    const primera = cruce.locator('conc-comparador tbody tr').first();
    await expect(primera.locator('th')).toHaveText('Autorización');
    await expect(primera.locator('td').nth(1)).toHaveText('675728');
    await expect(primera.locator('.resultado')).toHaveText('No coincide');
    await expect(page.getByRole('group', { name: 'Estado de los cruces' }).getByRole('button', { name: /Por confirmar/ })).toContainText('2');
    await expect(cruce.getByRole('button', { name: 'Confirmar' })).toBeVisible();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-29 las otras cuentas por cobrar del lote y el voucher van en una tabla con nombre, y lo que no coincide se dice en texto', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    const cruce = page.getByRole('article', { name: 'Vale 596700 · USD 243,41' });
    await cruce.getByRole('button', { name: 'Ver por qué espera y la comparación' }).click();
    const otras = cruce.getByRole('region', { name: 'Otras cuentas por cobrar con el mismo lote y número de vale (1)' });
    await expect(otras).toBeVisible();
    const fila = otras.getByRole('row').nth(1);
    await expect(fila).toContainText('AS-SINT-00047');
    // El lote y el voucher como están en el ERP, para buscarlos en sus cuentas por cobrar (AP-317)
    await expect(otras.getByRole('columnheader')).toHaveText([
      'Asiento',
      'Lote',
      'Vale',
      'Valor',
      'No coincide con el vale',
      'Fecha',
      'Autorización',
      'Ya cruzada con otro vale',
    ]);
    await expect(fila.getByRole('cell').nth(1)).toHaveText('00884644');
    await expect(fila.getByRole('cell').nth(2)).toHaveText('00596700');
    await expect(fila.getByRole('cell').nth(4)).toHaveText('autorización y valor');
    await expect(fila.getByRole('cell').nth(7)).toHaveText('No');
    await expect(cruce).not.toContainText('Se pueden elegir en su lugar');
    await expect(page.getByRole('article', { name: 'Vale 601188 · USD 48,00' }).getByRole('region')).toHaveCount(0);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-14 a 400 px los cruces no desplazan la página a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');
    await expect(page.locator('.cruce')).toHaveCount(2);

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
    for (const tarjeta of await page.locator('.cruce').all()) {
      const caja = await tarjeta.boundingBox();
      expect(caja!.x + caja!.width).toBeLessThanOrEqual(400);
    }
  });

  test('CP-RNF070-123 tras confirmar un cruce, el foco pasa al que ocupa su lugar (UXA-03; UXK-12)', async ({ page }) => {
    let confirmado = false;
    const api = apiDeLosCruces7();
    await conApiSintetica(page, api);
    const pagina = api['GET /cortes/7/matches-debiles'] as { content: { matchId: number }[]; totalElements: number };
    const primero = pagina.content[0].matchId;
    const sinElPrimero = { ...pagina, content: pagina.content.slice(1), totalElements: pagina.totalElements - 1 };
    await page.route('**/api/v1/cortes/7/matches-debiles?**', (ruta) =>
      ruta.fulfill({ contentType: 'application/json', body: JSON.stringify(confirmado ? sinElPrimero : pagina) }),
    );
    await page.route(`**/api/v1/matches/${primero}/confirmar`, (ruta) => {
      confirmado = true;
      return ruta.fulfill({
        contentType: 'application/json',
        body: JSON.stringify({ matchId: primero, estado: 'CONFIRMADO', confirmadoPor: 'Analista', confirmadoAt: '2026-12-01T10:00:00-05:00' }),
      });
    });
    await page.goto('/cortes/7/cruces');

    await page.locator(`li[data-cruce="${primero}"]`).getByRole('button', { name: 'Confirmar' }).click();
    await expect.poll(() => confirmado).toBe(true);
    const siguiente = sinElPrimero.content[0].matchId;
    await expect(page.locator(`li[data-cruce="${siguiente}"] button.desplegar`)).toBeFocused();
  });

  test('CP-RNF070-210 a 390 px, las acciones de la ventana se reparten el ancho, «Cancelar» primero; la ventana es modal (F20 y F17, AP-476)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    await page.getByRole('article', { name: 'Vale 596700 · USD 243,41' }).getByRole('button', { name: 'Rechazar' }).click();
    const ventana = page.getByRole('dialog', { name: 'Rechazar el cruce del vale 596700' });
    await expect(ventana).toHaveAttribute('aria-modal', 'true');
    const acciones = ventana.locator('.acciones');
    const cancelar = await acciones.getByRole('button', { name: 'Cancelar' }).boundingBox();
    const rechazar = await acciones.getByRole('button', { name: 'Rechazar' }).boundingBox();
    const pie = await acciones.boundingBox();
    expect(cancelar && rechazar && pie).toBeTruthy();
    if (cancelar && rechazar && pie) {
      expect(cancelar.x).toBeLessThan(rechazar.x);
      // Entre las dos llenan el pie, salvo sus rellenos y el hueco
      expect(cancelar.width + rechazar.width).toBeGreaterThan(pie.width * 0.8);
    }
    await ventana.getByRole('button', { name: 'Cancelar' }).click();
    expect(sinRespuesta).toEqual([]);
  });
});

