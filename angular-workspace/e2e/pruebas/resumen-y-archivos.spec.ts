import { expect, test } from '@playwright/test';
import { apiDeLosArchivos } from '../datos/archivos-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

/** Incremento 3 del rediseño (UX-05, AP-424): Resumen y Archivos recibidos con su estado en la dirección. */
test.describe('Resumen y Archivos recibidos (rediseño, incremento 3)', () => {
  test('CP-RNF070-101 la semana elegida en el Resumen va a la dirección y sigue igual al volver con «Atrás» (UXD-24)', async ({ page }) => {
    await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');
    const semana = page.getByLabel('Semana');
    await semana.fill('12/11/2026');
    await semana.blur();
    await expect(page).toHaveURL(/\/dashboard\?semana=2026-11-12$/);

    await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Archivos recibidos' }).click();
    await expect(page).toHaveURL(/\/ingesta/);
    await page.goBack();
    await expect(page).toHaveURL(/\/dashboard\?semana=2026-11-12$/);
    await expect(page.getByLabel('Semana')).toHaveValue('12/11/2026');
  });

  test('CP-RNF070-102 los filtros y el archivo abierto de Archivos recibidos sobreviven a recargar la página (UXD-24)', async ({ page }) => {
    const pedidas: string[] = [];
    page.on('request', (peticion) => {
      const url = new URL(peticion.url());
      if (url.pathname === '/api/v1/archivos') pedidas.push(url.search);
    });
    await conApiSintetica(page, apiDeLosArchivos());
    await page.goto('/ingesta?tipo=LIQUIDACION&size=100');

    await expect(page.getByRole('region', { name: 'Filtros de los archivos' }).getByRole('status')).toHaveText(
      '1 filtro activo: Tipo: Liquidación del liquidador',
    );
    await expect.poll(() => pedidas.at(-1)).toContain('tipo=LIQUIDACION');
    expect(pedidas.at(-1)).toContain('size=100');

    await page.getByRole('button', { name: 'Ver detalle de liquidacion-liq-a-sintetica.xlsx' }).click();
    await expect(page).toHaveURL(/archivo=31/);
    await page.reload();
    await expect(page.locator('conc-panel-lateral').getByText('Carga manual')).toBeVisible();
    await expect(page.getByRole('button', { name: 'liquidacion-liq-a-sintetica.xlsx: ver el archivo junto a la lista' })).toHaveAttribute(
      'aria-current',
      'true',
    );
  });

  test('CP-RNF070-103 anular un archivo pide el motivo en el mismo panel, sin otra ventana, y lo envía (UXM-21; UXC-10; AP-321)', async ({ page }) => {
    let cuerpo: unknown = null;
    await conApiSintetica(page, apiDeLosArchivos());
    await page.route('**/api/v1/archivos/31/anular', async (ruta) => {
      cuerpo = ruta.request().postDataJSON();
      await ruta.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
    });
    await page.goto('/ingesta?archivo=31');
    await page.getByRole('button', { name: 'Anular el archivo…' }).click();

    const dialogo = page.getByRole('group', { name: 'Anular el archivo' });
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    await expect(dialogo.getByRole('button', { name: 'Anular' })).toBeInViewport();
    // Cancelar devuelve las acciones, con el foco en la que abrió la confirmación
    await dialogo.getByRole('button', { name: 'Cancelar' }).click();
    const anular = page.getByRole('button', { name: 'Anular el archivo…' });
    await expect(anular).toBeFocused();
    await anular.click();
    await expect(dialogo).toContainText('ya no se usa para nada');
    await dialogo.getByRole('button', { name: 'Anular' }).click();
    await expect(dialogo.getByText('Escriba el motivo')).toBeVisible();
    await dialogo.getByLabel('Motivo de la anulación (obligatorio)').fill('Semana equivocada');
    await dialogo.getByRole('button', { name: 'Anular' }).click();

    await expect(dialogo).toHaveCount(0);
    expect(cuerpo).toEqual({ motivo: 'Semana equivocada' });
    await expect(page).not.toHaveURL(/archivo=31/);
  });

  test('CP-RNF070-219 la huella del archivo va abreviada, en la monoespaciada y por encima de los 12 px, con «Copiar» (F35, AP-476; M16)', async ({ page }) => {
    await conApiSintetica(page, apiDeLosArchivos());
    await page.goto('/ingesta?archivo=31');
    const huella = page.locator('conc-panel-lateral conc-copiable .valor');
    await expect(huella.locator('[aria-hidden]')).toHaveText('000000000000…');
    await expect(huella).toHaveCSS('font-size', '13px');
    await expect(page.locator('conc-panel-lateral').getByRole('button', { name: 'Copiar la huella completa' })).toBeVisible();
  });

  test('CP-RNF070-227 el panel del archivo lleva «Descargar el original» y «Anular el archivo…» al pie, a la vista (F45, AP-485)', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosArchivos());
    await page.goto('/ingesta?archivo=31');
    const pie = page.locator('conc-panel-lateral footer.pie');
    await expect(pie.getByRole('button', { name: /Descargar el original/ })).toBeInViewport();
    await expect(pie.getByRole('button', { name: 'Anular el archivo…' })).toBeInViewport();
    await expect(page.locator('conc-panel-lateral .cuerpo').getByRole('button', { name: /Descargar el original|Anular el archivo/ })).toHaveCount(0);
    expect(sinRespuesta).toEqual([]);
  });
});

