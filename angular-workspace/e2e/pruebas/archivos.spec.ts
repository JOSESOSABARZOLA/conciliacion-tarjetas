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

    const ver = page.getByRole('button', { name: 'Ver detalle de liquidacion-liq-a-sintetica.xlsx' });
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

  test('CP-RNF070-64 mientras el servidor no responde, la carga muestra su avance con el formulario quieto, y la respuesta la reemplaza', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosArchivos());
    // El servidor retiene su respuesta. Interceptada, la subida no informa su avance: las fases se prueban en la unitaria
    let responder = (): void => undefined;
    const retenida = new Promise<void>((resolver) => (responder = resolver));
    await page.route(
      (url) => url.pathname === '/api/v1/archivos',
      async (ruta) => {
        if (ruta.request().method() !== 'POST') {
          await ruta.fallback();
          return;
        }
        await retenida;
        await ruta.fulfill({
          status: 201,
          contentType: 'application/json',
          body: JSON.stringify({ id: 40, estado: 'VALIDADO', totalRegistros: 120, totalMonto: '1520.30', rechazados: [] }),
        });
      },
    );
    await page.goto('/carga');
    await page.getByRole('combobox', { name: /Liquidador/ }).click();
    await page.getByRole('option').first().click();
    await page
      .locator('input[type="file"]')
      .setInputFiles({ name: 'liquidacion-sintetica.zip', mimeType: 'application/zip', buffer: Buffer.alloc(2048, 1) });
    await page.getByRole('button', { name: 'Cargar y validar' }).click();

    const progreso = page.locator('conc-avance-de-la-carga');
    await expect(page.getByRole('progressbar', { name: 'Avance de la carga de liquidacion-sintetica.zip' })).toBeVisible();
    await expect(progreso).toContainText('liquidacion-sintetica.zip');
    await expect(page.getByRole('button', { name: 'Cargando…' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Elegir archivo' })).toBeDisabled();
    await expect(page.getByRole('radio').first()).toBeDisabled();

    responder();
    await expect(page.locator('.alerta--exito')).toContainText('Archivo recibido y validado');
    await expect(progreso).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Cargar y validar' })).toBeEnabled();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-003-03-11 una entrega aceptada con archivos rechazados los muestra en rojo con su motivo, también a 400 px (AP-407)', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosArchivos());
    await page.route(
      (url) => url.pathname === '/api/v1/archivos',
      async (ruta) => {
        if (ruta.request().method() !== 'POST') {
          await ruta.fallback();
          return;
        }
        await ruta.fulfill({
          status: 201,
          contentType: 'application/json',
          body: JSON.stringify({
            id: 40,
            estado: 'VALIDADO',
            totalRegistros: 120,
            totalMonto: '1520.30',
            rechazados: [
              {
                id: 42,
                nombre: 'sintetico-visa.xls',
                motivo: 'El total de un bloque no cuadra con su detalle: valor_total del total es 100.00 y el detalle suma 112.00',
              },
            ],
          }),
        });
      },
    );
    await page.goto('/carga');
    await page.getByRole('combobox', { name: /Liquidador/ }).click();
    await page.getByRole('option').first().click();
    await page
      .locator('input[type="file"]')
      .setInputFiles({ name: 'liquidacion-sintetica.zip', mimeType: 'application/zip', buffer: Buffer.alloc(2048, 1) });
    await page.getByRole('button', { name: 'Cargar y validar' }).click();

    await expect(page.getByRole('heading', { name: 'Entrega recibida, pero 1 de sus archivos se rechazó' })).toBeVisible();
    const aviso = page.getByRole('alert');
    await expect(aviso).toContainText('sintetico-visa.xls');
    await expect(aviso).toContainText('el detalle suma 112.00');
    // El resultado sale debajo del formulario: la pantalla baja hasta él
    await expect(aviso).toBeInViewport({ ratio: 1 });
    await page.setViewportSize({ width: 400, height: 800 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });
});
