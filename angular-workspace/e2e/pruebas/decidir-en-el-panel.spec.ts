import { expect, Page, test } from '@playwright/test';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

/** Los errores del corte, con el del vale 771045 listo para aceptar su diferencia o conciliar con sus líneas. */
async function abrirErrores(page: Page, ancho: number): Promise<void> {
  const api = apiDeLosErrores7();
  const pagina = api['GET /cortes/7/errores'] as { content: { voucher: string }[] };
  pagina.content = pagina.content.map((fila) =>
    fila.voucher === '771045'
      ? { ...fila, accionesDisponibles: ['MARCAR_INVESTIGACION', 'CONCILIAR_VARIAS_LINEAS', 'ACEPTAR_AJUSTE'] }
      : fila,
  );
  await page.setViewportSize({ width: ancho, height: 900 });
  await conApiSintetica(page, api);
  // El mismo rastro sintético para cualquiera
  await page.route('**/api/v1/errores/*/rastro', (ruta) => ruta.fulfill({ json: api['GET /errores/1/rastro'] }));
  await page.goto('/cortes/7/errores');
}

test.describe('Decidir dentro del panel (M07 y M08)', () => {
  for (const ancho of [1440, 1280, 1024, 390]) {
    test(`CP-RNF070-273 a ${ancho} px, «Aceptar la diferencia» desde la fila abre el rastro con su paso, sin otra ventana, y sus botones a la vista`, async ({
      page,
    }) => {
      await abrirErrores(page, ancho);
      const fila = page.locator('tbody tr').filter({ hasText: '771045' });
      await fila.getByRole('button', { name: 'Aceptar la diferencia: vale 771045' }).click();
      const panel = page.locator('conc-panel-lateral aside');
      const paso = panel.getByRole('group', { name: 'Aceptar la diferencia' });
      await expect(paso.getByRole('radio').first()).toBeFocused();
      await expect(page.locator('mat-dialog-container')).toHaveCount(0);
      await expect(page.locator('[aria-modal="true"]')).toHaveCount(ancho < 1280 ? 1 : 0);
      await expect(paso.getByRole('heading')).toBeInViewport({ ratio: 1 });
      await expect(paso.getByRole('button', { name: 'Aceptar la diferencia' })).toBeInViewport({ ratio: 1 });
      // Los botones ocupan el lugar del pie: pegados al borde de abajo del panel
      const caja = await panel.boundingBox();
      const pie = await paso.locator('.pie-del-paso').boundingBox();
      expect(Math.abs(pie!.y + pie!.height - (caja!.y + caja!.height))).toBeLessThanOrEqual(2);
      expect(await panel.evaluate((aside) => aside.scrollWidth - aside.clientWidth)).toBeLessThanOrEqual(0);
      await page.keyboard.press('Escape');
      await expect(panel.getByRole('button', { name: 'Aceptar la diferencia' })).toBeFocused();
    });
  }

  test('CP-RNF070-274 desde la hoja inferior, «Conciliar con sus líneas» abre el rastro con el foco en la justificación', async ({ page }) => {
    await abrirErrores(page, 390);
    await page.getByRole('button', { name: 'Más acciones del vale 771045' }).click();
    await page.getByRole('button', { name: 'Conciliar con sus líneas' }).click();
    const texto = page.getByRole('textbox', { name: 'Justificación (obligatorio)' });
    await expect(texto).toBeFocused();
    await texto.fill('Mismo cobro');
    // El velo tampoco pierde lo escrito
    await page.getByRole('button', { name: 'Cerrar el rastro' }).click();
    await expect(page.getByRole('button', { name: 'Seguir escribiendo' })).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(texto).toBeFocused();
    await expect(texto).toHaveValue('Mismo cobro');
  });

  const NAVEGABLES = [
    { pantalla: 'errores', ruta: '/cortes/7/errores', parametro: 'rastro', nombre: 'Error' },
    { pantalla: 'vales', ruta: '/cortes/7/vales', parametro: 'vale', nombre: 'Vale' },
    { pantalla: 'estado-de-cuenta', ruta: '/cortes/7/estado-cuenta?resultado=AMARILLO', parametro: 'liquidacion', nombre: 'Liquidación' },
  ];
  for (const { pantalla, ruta, parametro, nombre } of NAVEGABLES) {
    test(`CP-RNF070-275 ${pantalla}: Anterior y Siguiente recorren la página, con la posición y el registro en la dirección, sin llenar el historial`, async ({
      page,
    }) => {
      const api = PANTALLAS.find((una) => una.nombre === pantalla)!.api();
      await page.setViewportSize({ width: 1440, height: 900 });
      await conApiSintetica(page, api);
      if (pantalla === 'errores') {
        await page.route('**/api/v1/errores/*/rastro', (peticion) => peticion.fulfill({ json: api['GET /errores/1/rastro'] }));
      }
      await page.goto(ruta);
      const numeros = page.locator('tbody .abre-detalle');
      await numeros.first().click();
      const total = await numeros.count();
      const panel = page.locator('conc-panel-lateral aside');
      const siguiente = panel.getByRole('button', { name: `${nombre} siguiente` });
      await expect(panel.locator('.posicion')).toHaveText(`1 de ${total}`);
      await expect(panel.getByRole('button', { name: `${nombre} anterior` })).toHaveAttribute('aria-disabled', 'true');
      await expect(page).toHaveURL(new RegExp(`[?&]${parametro}=\\d+`));
      const historial = await page.evaluate(() => history.length);
      if (total > 1) {
        const primera = page.url();
        await siguiente.click();
        await expect(panel.locator('.posicion')).toHaveText(`2 de ${total}`);
        await expect(panel.locator('[aria-live]')).toHaveText(`${nombre} 2 de ${total} en esta página`);
        await expect(siguiente).toBeFocused();
        await expect.poll(() => page.url()).not.toBe(primera);
      }
      expect(await page.evaluate(() => history.length)).toBe(historial);
      // Recargar lo devuelve abierto; cerrar lo quita de la dirección
      await page.reload();
      await expect(panel.locator('.posicion')).toHaveText(`${Math.min(2, total)} de ${total}`);
      await panel.getByRole('button', { name: /^Cerrar/ }).click();
      await expect(panel).toHaveCount(0);
      await expect(page).not.toHaveURL(new RegExp(`${parametro}=`));
    });
  }

  test('CP-RNF070-276 tras pasar a otro error, al cerrar el foco va al vale que se estaba viendo', async ({ page }) => {
    await abrirErrores(page, 1440);
    const numeros = page.locator('tbody .abre-detalle');
    await numeros.first().click();
    const panel = page.locator('conc-panel-lateral aside');
    await panel.getByRole('button', { name: 'Error siguiente' }).click();
    await expect(panel.locator('.posicion')).toHaveText(/^2 de/);
    await page.keyboard.press('Escape');
    await expect(numeros.nth(1)).toBeFocused();
  });

  test('CP-RNF070-285 archivos: con el motivo de anular escrito, cerrar, otra fila y cambiar de pantalla avisan antes de perderlo (N12)', async ({ page }) => {
    const archivos = PANTALLAS.find((una) => una.nombre === 'archivos')!;
    await page.setViewportSize({ width: 1440, height: 900 });
    await conApiSintetica(page, archivos.api());
    await page.goto(archivos.ruta);
    await archivos.antes?.(page);
    await page.getByRole('button', { name: 'Anular el archivo…' }).click();
    const paso = page.getByRole('group', { name: 'Anular el archivo' });
    const motivo = paso.getByRole('textbox');
    await expect(motivo).toBeFocused();
    await motivo.fill('Semana equivocada');
    const salidas = [
      () => page.getByRole('button', { name: 'Cerrar el detalle del archivo' }).click(),
      () => page.locator('tbody .abre-detalle').last().click(),
      () => page.getByRole('link', { name: 'Cortes', exact: true }).click(),
      () => paso.getByRole('button', { name: 'Cancelar' }).click(),
    ];
    for (const salir of salidas) {
      await salir();
      await expect(paso).toContainText('Tiene un texto escrito. Si sale, se pierde.');
      await paso.getByRole('button', { name: 'Seguir escribiendo' }).click();
      await expect(motivo).toHaveValue('Semana equivocada');
      await expect(motivo).toBeFocused();
    }
    await page.keyboard.press('Escape');
    await paso.getByRole('button', { name: 'Descartar y salir' }).click();
    await expect(paso).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Anular el archivo…' })).toBeFocused();
  });

  test('CP-RNF070-286 «Tomar» desde el rastro no cierra el panel, tampoco cuando va encima (N12)', async ({ page }) => {
    await abrirErrores(page, 1024);
    await page.route('**/api/v1/errores/*/rastro', (peticion) => peticion.fulfill({ json: apiDeLosErrores7()['GET /errores/1/rastro'] }));
    await page.route(/\/api\/v1\/errores\/\d+$/, (peticion) => peticion.fulfill({ json: {} }));
    await page.locator('tbody tr').filter({ hasText: '771045' }).locator('.abre-detalle').click();
    const panel = page.locator('conc-panel-lateral aside');
    await panel.getByRole('button', { name: 'Tomar' }).click();
    await expect(panel).toContainText('Lo tomó usted: el error queda en investigación.');
    expect(await panel.evaluate((uno) => uno.contains(document.activeElement))).toBe(true);
  });
});
