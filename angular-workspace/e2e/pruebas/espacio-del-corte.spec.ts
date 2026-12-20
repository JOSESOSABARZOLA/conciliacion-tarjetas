import { expect, test } from '@playwright/test';
import { apiDelCorte7 } from '../datos/corte-de-ejemplo';
import { apiDeLosCortes } from '../datos/cortes-de-ejemplo';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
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
    const pestanas = page.getByRole('tablist', { name: 'Pantallas del corte' });

    await expect(pestanas.getByRole('tab')).toHaveText([
      /^\s*Resumen\s*$/,
      /^\s*Estado de cuenta , 0 liquidaciones por decidir$/,
      /^\s*Cruces , 2 por confirmar$/,
      /^\s*Errores , 4 abiertos$/,
      /^\s*Vales\s*$/,
      /^\s*Archivo para el ERP\s*$/,
      /^\s*Exportables\s*$/,
    ]);
    await expect(pestanas.getByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true');
    // En «Resumen» la línea del corte no se repite: lo dice su título (F9, AP-454); en las demás pestañas, sí
    await expect(page.locator('.contexto-del-corte')).toHaveCount(0);
    await expect(page.locator('h1')).toContainText('Liquidador A');
    await pestanas.getByRole('tab', { name: 'Vales' }).click();
    await expect(page.locator('.contexto-del-corte')).toContainText('Liquidador A');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-108 el auditor abre la pestaña del ERP en consulta: ve los archivos y no puede generar (AP-417)', async ({ page }) => {
    await conApiSintetica(page, { ...apiDeLaExportacion7(), 'GET /me': AUDITOR });
    await page.goto('/cortes/7');
    await page.getByRole('tablist', { name: 'Pantallas del corte' }).getByRole('tab', { name: 'Archivo para el ERP' }).click();

    await expect(page).toHaveURL(/\/cortes\/7\/erp$/);
    await expect(page.getByText('Consulta: las acciones sobre el archivo para el ERP las hace quien opera.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Generar el archivo' })).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Descargar' })).toHaveCount(0);
    await expect(page.getByRole('heading', { name: 'Archivos de este corte' })).toBeVisible();
  });
});
