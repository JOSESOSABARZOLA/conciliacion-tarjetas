import { expect, test } from '@playwright/test';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { apiDeLaAuditoria } from '../datos/auditoria-de-ejemplo';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Correcciones de la revisión de cierre', () => {
  test('CP-RNF070-313 con el corte conciliado, Estado de cuenta lleva a elegir el pago y no de vuelta a General (F1)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    await expect(page.getByText('El corte ya se concilió con las cuentas por cobrar.')).toBeVisible();
    await expect(page.getByRole('link', { name: 'Ir a conciliar con las cuentas por cobrar' })).toHaveCount(0);
    await page.getByRole('button', { name: 'Revisar', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Elegir el pago' })).toBeVisible();
  });

  test('CP-RNF070-314 los filtros de Histórico y Auditoría se aplican al cambiar, y «Limpiar filtros» solo sale con alguno y devuelve el foco (F20)', async ({
    page,
  }) => {
    for (const [ruta, api] of [
      ['/historico', apiDeLasConsultas()],
      ['/auditoria', apiDeLaAuditoria()],
    ] as const) {
      await conApiSintetica(page, api);
      await page.goto(ruta);
      await expect(page.locator('tbody tr').first()).toBeVisible();
      const limpiar = page.getByRole('button', { name: 'Limpiar filtros' });
      await expect(limpiar).toHaveCount(0);
      await page.getByRole('combobox', { name: 'Liquidador' }).click();
      await page.getByRole('option', { name: 'Liquidador A' }).click();
      await expect(page).toHaveURL(/liquidador=1/);
      await page.getByLabel('Desde').fill('12/11/2026');
      await page.getByLabel('Desde').press('Enter');
      await expect(page).toHaveURL(/desde=2026-11-12/);
      await limpiar.click();
      await expect(page).not.toHaveURL(/liquidador|desde/);
      await expect(limpiar).toHaveCount(0);
      await expect(page.locator('conc-filtros input, conc-filtros [role="combobox"]').first()).toBeFocused();
    }
  });

  test('CP-RNF070-315 lo que no coincide y por qué no se elige un cruce se leen sin depender del color ni del lector (F12, F21)', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/cortes/7/errores?rastro=1');
    const distinto = page.locator('.comparacion td.no-coincide').first();
    await expect(distinto.getByText('No coincide')).toBeInViewport();
    await expect(distinto.locator('conc-icono')).toBeVisible();

    await conApiSintetica(page, apiDeLosCruces7());
    await page.goto('/cortes/7/cruces');
    const motivo = page.getByText('Tiene otras candidatas: se confirma de uno en uno.');
    expect((await motivo.boundingBox())!.width).toBeGreaterThan(100);
  });

  test('CP-RNF070-317 el liquidador y el ERP se llaman igual en Reportes, Errores y Estado de cuenta (F8 a F11)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    await expect(page.locator('tbody tr').filter({ hasText: '20700846' }).first()).toContainText('Falta el pago');

    await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/cortes/7/exportables');
    await expect(page.getByRole('heading', { name: 'Para el liquidador', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Descargar Vales sin conciliar' })).toBeVisible();

    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/cortes/7/errores?rastro=1');
    await expect(page.locator('.comparacion').getByRole('columnheader', { name: 'Liquidador' })).toBeVisible();
  });
});
