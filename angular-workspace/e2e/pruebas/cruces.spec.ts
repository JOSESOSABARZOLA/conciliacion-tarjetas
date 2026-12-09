import { expect, test } from '@playwright/test';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Cruces por confirmar (rediseño, plan §7)', () => {
  test('CP-RNF070-13 cada cruce es una tarjeta con su nombre, y lo que no coincide se dice en texto, no solo en color', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    const cruce = page.getByRole('article', { name: 'Voucher 596700 · USD 243,41' });
    await expect(cruce).toBeVisible();
    await expect(cruce.locator('.comparacion .difiere')).toHaveCount(1);
    await expect(cruce.locator('.comparacion .difiere')).toHaveText('675728');
    await expect(cruce.locator('.comparacion tbody tr', { hasText: 'Autorización' }).locator('.resultado')).toHaveText('No coincide');
    await expect(page.getByRole('group', { name: 'Estado de los cruces' }).getByRole('button', { name: /Por confirmar/ })).toContainText('2');
    await expect(cruce.getByRole('button', { name: 'Confirmar' })).toBeVisible();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-29 las otras cuentas por cobrar del lote y el voucher van en una tabla con nombre, y lo que no coincide se dice en texto', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces-propuestos');

    const cruce = page.getByRole('article', { name: 'Voucher 596700 · USD 243,41' });
    const otras = cruce.getByRole('region', { name: 'Otras cuentas por cobrar con el mismo lote y voucher (1)' });
    await expect(otras).toBeVisible();
    const fila = otras.getByRole('row').nth(1);
    await expect(fila).toContainText('AS-SINT-00047');
    // El lote y el voucher como están en el ERP, para buscarlos en sus cuentas por cobrar (AP-317)
    await expect(otras.getByRole('columnheader')).toHaveText([
      'Asiento',
      'Lote',
      'Voucher',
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
    await expect(page.getByRole('article', { name: 'Voucher 601188 · USD 48,00' }).getByRole('region')).toHaveCount(0);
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
});
