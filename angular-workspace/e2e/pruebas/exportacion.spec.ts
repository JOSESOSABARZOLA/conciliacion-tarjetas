import { expect, test } from '@playwright/test';
import { apiDeLaExportacion7, EXPORTACIONES_DEL_CORTE_7 } from '../datos/exportacion-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Archivo para el ERP (rediseño, plan §7)', () => {
  test('CP-RNF070-22 «Generar» deshabilitado dice por qué, y «Antes de generar» cambia al exportar solo lo conciliado', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/exportacion/7');

    const generar = page.getByRole('button', { name: 'Generar el archivo' });
    await expect(generar).toBeDisabled();
    await expect(generar).toHaveAccessibleDescription(/Quedan 4 errores abiertos/);
    const antes = page.getByRole('region', { name: 'Antes de generar' });
    await expect(antes.getByRole('listitem').first()).toContainText('No cumple: 4 errores abiertos');
    await expect(antes).toContainText('Aviso: 2 cruces débiles sin confirmar');

    await page.getByRole('checkbox', { name: 'Exportar solo lo conciliado aunque queden errores abiertos' }).check();
    await expect(generar).toBeEnabled();
    await expect(antes.getByRole('listitem').first()).toContainText('Aviso: 4 errores abiertos; no entran en el archivo');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF075-11 la vista previa muestra el control contable del backend tal cual, sin restar', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/cortes/7/erp');

    await page.getByLabel('Fecha contable').fill('30/11/2026');
    await page.getByRole('button', { name: 'Ver la vista previa' }).click();
    const vista = page.getByRole('region', { name: 'Vista previa' });
    // Reescrita en el incremento 6 (AP-428): el control común (UXC-25) con las cuatro cifras del contrato y su veredicto
    const control = vista.getByRole('region', { name: 'Control contable' });
    await expect(control).toContainText('Cuadra al centavo');
    // CP-RNF070-211: dentro de la sección, sin otro marco (F34, AP-476)
    await expect(vista.locator('conc-control')).toHaveClass(/incrustado/);
    await expect(control.locator('.cifras .valor')).toHaveText(['USD 4.910,44', 'USD 668,47', 'USD 4.241,97', 'USD 0,00']);
    await expect(vista.locator('tbody tr')).toHaveCount(3);
    await expect(page.getByRole('region', { name: 'Antes de generar' })).toContainText('Cumple: la última corrida cuadra al centavo');
    // CP-RNF070-242: las reglas por su nombre, nunca por su código (UXI-11; M14)
    await expect(page.getByRole('region', { name: 'Antes de generar' })).not.toContainText('CORRIDA_CUADRA');
    await expect(page.getByRole('region', { name: 'Antes de generar' })).toContainText('Cumple: todas las líneas llevan su cuenta, su valor y su documento');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-132 por debajo de 1024 px se consulta, con el aviso de usar un equipo de escritorio (UXS-12)', async ({ page }) => {
    await page.setViewportSize({ width: 720, height: 900 });
    await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/cortes/7/erp');

    await expect(page.getByText('Para generar el archivo, use un equipo de escritorio.')).toBeVisible();
    await expect(page.getByRole('region', { name: 'Antes de generar' })).toBeVisible();
    await expect(page.locator('.comprobante')).toHaveCount(3);
    await expect(page.getByRole('button', { name: 'Generar el archivo' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: /^Más acciones/ })).toHaveCount(0);
  });

  test('CP-RNF070-23 a 400 px la pantalla no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/exportacion/7');
    await expect(page.locator('.comprobante')).toHaveCount(3);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-RNF070-200 al cerrar una ventana abierta desde el menú «Más acciones», el foco vuelve a él (F2, AP-476)', async ({ page }) => {
    const depositada = { ...EXPORTACIONES_DEL_CORTE_7[0], estado: 'DEPOSITADA' };
    const { sinRespuesta } = await conApiSintetica(page, { ...apiDeLaExportacion7(), 'GET /exportaciones': [depositada] });
    await page.goto('/exportacion/7');

    const acciones = page.getByRole('button', { name: `Más acciones de ${depositada.nombre}` });
    await acciones.click();
    await page.getByRole('menuitem', { name: 'Registrar rechazo' }).click();
    const ventana = page.getByRole('dialog', { name: /Registrar el rechazo/ });
    await expect(ventana).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(ventana).toHaveCount(0);
    await expect(acciones).toBeFocused();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-228 la etiqueta flotante de un campo se ve a 12 px, el mínimo del panel (F40, AP-485)', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLaExportacion7());
    await page.goto('/exportacion/7');
    const campo = page.getByRole('textbox', { name: /Fecha contable/ });
    await campo.fill('30/11/2026');
    const etiqueta = page.locator('mat-form-field', { has: campo }).locator('.mdc-floating-label--float-above');
    await expect(etiqueta).toBeVisible();
    // El tamaño que se ve: el calculado por la escala con la que Material la encoge
    const visto = await etiqueta.evaluate((nodo) => {
      const estilo = getComputedStyle(nodo);
      const escala = new DOMMatrixReadOnly(estilo.transform === 'none' ? undefined : estilo.transform).a;
      return Number(estilo.fontSize.replace('px', '')) * escala;
    });
    expect(Math.round(visto * 10) / 10).toBeGreaterThanOrEqual(12);
    expect(sinRespuesta).toEqual([]);
  });
});

