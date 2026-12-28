import { expect, test } from '@playwright/test';
import { apiDelCorte7 } from '../datos/corte-de-ejemplo';
import { apiDeLosCortes } from '../datos/cortes-de-ejemplo';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { apiDeLaExportacion7 } from '../datos/exportacion-de-ejemplo';
import { AUDITOR } from '../datos/semana-de-ejemplo';
import { apiDelVoucher501 } from '../datos/voucher-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

/** Incremento 4a del rediseño (UX-05, AP-425): el espacio del corte, sus pestañas y las rutas nuevas (UXD-21). */
test.describe('Espacio del corte (rediseño, incremento 4a)', () => {
  test('CP-RNF070-106 las direcciones de antes redirigen a las nuevas, con sus parámetros (UXD-21)', async ({ page }) => {
    await conApiSintetica(page, {
      ...apiDeLosCortes(),
      ...apiDeLosCruces7(),
      ...apiDelVoucher501(),
      ...apiDeLaExportacion7(),
      ...apiDeLosErrores7(),
    });
    for (const [antes, despues] of [
      ['/errores/7?rastro=1', /\/cortes\/7\/errores\?rastro=1$/],
      ['/exportacion/7', /\/cortes\/7\/erp$/],
      ['/cortes/7/cruces-propuestos', /\/cortes\/7\/cruces$/],
      ['/cortes/7/vouchers/501', /\/cortes\/7\/vales\/501$/],
      ['/corridas', /\/cortes$/],
    ] as const) {
      await page.goto(antes);
      await expect(page, antes).toHaveURL(despues);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    }
  });

  test('CP-RNF070-107 las pestañas del corte llevan los contadores del servidor y la abierta está elegida (NAV-2)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');
    // Enlaces de navegación en varias filas en todos los anchos (AP-459)
    const pestanas = page.getByRole('navigation', { name: 'Pantallas del corte' });

    await expect(pestanas.getByRole('link')).toHaveText([
      /^\s*General\s*$/,
      // Ninguna por decidir y una por revisar: solo su propio indicador, sin sumarse (F1 de la crítica 2)
      /^\s*Estado de cuenta , 1 por revisar$/,
      /^\s*Cruces , 2 por confirmar$/,
      /^\s*Errores , 4 abiertos$/,
      /^\s*Sobrantes , 0 sin exportar$/,
      /^\s*Vales\s*$/,
      /^\s*Archivo para el ERP\s*$/,
      /^\s*Exportables\s*$/,
    ]);
    await expect(pestanas.getByRole('link', { name: 'General', exact: true })).toHaveAttribute('aria-current', 'page');
    // En «General» la línea del corte no se repite: lo dice su título (F9, AP-454); en las demás pestañas, sí
    await expect(page.locator('.contexto-del-corte')).toHaveCount(0);
    await expect(page.locator('h1')).toContainText('Liquidador A');
    await pestanas.getByRole('link', { name: 'Vales', exact: true }).click();
    await expect(page.locator('.contexto-del-corte')).toContainText('Liquidador A');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-248 cada pestaña lleva un título corto; el liquidador y el periodo, una sola vez, en la banda (UXC-37, F25)', async ({ page }) => {
    await conApiSintetica(page, {
      ...apiDelCorte7(),
      ...apiDelEstadoDeCuenta7(),
      ...apiDeLosCruces7(),
      ...apiDeLosErrores7(),
      ...apiDeLaExportacion7(),
    });
    for (const [ruta, titulo] of [
      ['estado-cuenta', 'Estado de cuenta'],
      ['cruces', 'Cruces por confirmar'],
      ['errores', 'Errores'],
      ['erp', 'Archivo para el ERP'],
    ]) {
      await page.goto(`/cortes/7/${ruta}`);
      await expect(page.getByRole('heading', { level: 1 })).toHaveText(titulo);
      const banda = page.getByRole('group', { name: 'Corte', exact: true });
      await expect(banda).toContainText('Liquidador A');
      await expect(banda).toContainText('Corte del 12 al 16-nov-2026');
      await expect(page.locator('conc-encabezado')).not.toContainText('Corte del');
    }
  });

  test('CP-RNF070-108 el auditor abre la pestaña del ERP en consulta: ve los archivos y no puede generar (AP-417)', async ({ page }) => {
    await conApiSintetica(page, { ...apiDeLaExportacion7(), 'GET /me': AUDITOR });
    await page.goto('/cortes/7');
    await page.getByRole('navigation', { name: 'Pantallas del corte' }).getByRole('link', { name: 'Archivo para el ERP' }).click();

    await expect(page).toHaveURL(/\/cortes\/7\/erp$/);
    await expect(page.getByText('Consulta: las acciones sobre el archivo para el ERP las hace quien opera.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Generar el archivo' })).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Descargar' })).toHaveCount(0);
    await expect(page.getByRole('heading', { name: 'Archivos de este corte' })).toBeVisible();
  });

  test('CP-RNF070-164 por debajo de 1280 px las pestañas van en varias filas: todas a la vista, con sus contadores y la abierta marcada (F22, AP-454)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7());
    for (const ancho of [1024, 400, 320]) {
      await page.setViewportSize({ width: ancho, height: 800 });
      await page.goto('/cortes/7');
      const pantallas = page.getByRole('navigation', { name: 'Pantallas del corte' });
      const enlaces = pantallas.getByRole('link');
      await expect(enlaces).toHaveCount(8);
      await expect(pantallas.getByRole('tab')).toHaveCount(0);
      await expect(pantallas.getByRole('link', { name: 'General', exact: true })).toHaveAttribute('aria-current', 'page');
      await expect(pantallas.getByRole('link', { name: 'Errores , 4 abiertos' })).toBeVisible();
      await expect(pantallas.getByRole('link', { name: 'Cruces , 2 por confirmar' })).toBeVisible();
      for (const enlace of await enlaces.all()) {
        const caja = await enlace.boundingBox();
        expect(caja && caja.x >= 0 && caja.x + caja.width <= ancho).toBe(true);
      }
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(ancho);
    }
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-165 la tabla de vales deja vale, estado y valor primero, el vale a la vista y el encabezado fijo en su caja (F24, AP-454)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7());
    await page.setViewportSize({ width: 1024, height: 700 });
    await page.goto('/cortes/7/vales');
    const tabla = page.getByRole('table', { name: /Vales del corte/ });
    await expect(tabla.locator('thead th').nth(0)).toHaveText('Vale');
    await expect(tabla.locator('thead th').nth(1)).toHaveText('Estado');
    await expect(tabla.locator('thead th').nth(2)).toHaveText('Valor (USD)');

    const caja = page.locator('.caja-tabla--larga');
    expect(await caja.evaluate((nodo) => nodo.scrollWidth > nodo.clientWidth)).toBe(true);
    // Desplazada a lo ancho, el número del vale, que abre su detalle, sigue a la vista (N07)
    await caja.evaluate((nodo) => nodo.scrollTo({ left: nodo.scrollWidth }));
    const bordeIzquierdo = await caja.evaluate((nodo) => nodo.getBoundingClientRect().left);
    const vale = await tabla.locator('tbody .abre-detalle').first().boundingBox();
    expect(vale && vale.x >= bordeIzquierdo && vale.x < bordeIzquierdo + 60).toBe(true);

    // Desplazada la caja hacia abajo, el encabezado sigue arriba de ella
    await caja.evaluate((nodo) => nodo.scrollTo({ top: nodo.scrollHeight }));
    const arriba = await caja.evaluate((nodo) => nodo.getBoundingClientRect().top);
    const encabezado = await tabla.locator('thead th').first().boundingBox();
    expect(encabezado && Math.abs(encabezado.y - arriba) <= 2).toBe(true);
    expect(sinRespuesta).toEqual([]);
  });
});
