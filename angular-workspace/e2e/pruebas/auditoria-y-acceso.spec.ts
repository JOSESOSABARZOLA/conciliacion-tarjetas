import { expect, test } from '@playwright/test';
import { apiDeLaAuditoria } from '../datos/auditoria-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Auditoría y acceso (rediseño, plan §7)', () => {
  test('CP-RNF070-26 el detalle de un evento se abre junto a la lista, Esc lo cierra y el foco vuelve a la fila', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLaAuditoria());
    await page.goto('/auditoria');

    const ver = page.getByRole('button', { name: 'Ver detalle del evento 31' });
    await ver.click();
    const panel = page.getByRole('region', { name: 'Evento 31' });
    await expect(panel).toBeVisible();
    await expect(panel).toContainText('Plantilla plantilla');
    await expect(panel).toContainText('No se guardó');
    await expect(page.locator('tbody tr.elegida')).toContainText('Generó el archivo para el ERP');

    await page.keyboard.press('Escape');
    await expect(panel).toBeHidden();
    await expect(ver).toBeFocused();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-137 los filtros de la auditoría sobreviven a recargar la página (UXD-24)', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await conApiSintetica(page, apiDeLaAuditoria());
    await page.goto('/auditoria');
    await page.getByRole('button', { name: 'Más acciones del evento 31' }).click();
    await page.getByRole('menuitem', { name: 'Filtrar por este evento' }).click();
    await expect(page).toHaveURL(/eventos=/);

    await page.reload();
    await expect(page.getByRole('combobox', { name: 'Eventos' })).toContainText('Generó el archivo para el ERP');
    await expect(page.locator('tbody tr').first()).toBeVisible();
  });

  test('CP-RNF070-27 a 400 px la auditoría abre el detalle como diálogo y no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLaAuditoria());
    await page.goto('/auditoria');
    await expect(page.locator('tbody tr')).toHaveCount(3);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);

    await page.getByRole('button', { name: 'Ver detalle del evento 31' }).click();
    await expect(page.getByRole('dialog', { name: 'Evento 31' })).toHaveAttribute('aria-modal', 'true');
  });

  test('CP-RNF070-28 el acceso presenta la aplicación y pide solo el correo, también a 400 px', async ({ page }) => {
    await conApiSintetica(page, { 'GET /me': { estado: 401, cuerpo: { title: 'Sin sesión' } } });
    for (const ancho of [1440, 400]) {
      await page.setViewportSize({ width: ancho, height: 900 });
      await page.goto('/acceso');
      await expect(page.getByRole('region', { name: 'Presentación' })).toContainText('Conciliación de tarjetas');
      await expect(page.getByRole('heading', { level: 1, name: 'Entrar' })).toBeVisible();
      await expect(page.getByLabel('Correo')).toBeVisible();
      await expect(page.locator('input[type="password"]')).toHaveCount(0);
      expect(await page.evaluate(() => document.documentElement.scrollWidth), `${ancho}`).toBeLessThanOrEqual(ancho);
    }
  });
});
