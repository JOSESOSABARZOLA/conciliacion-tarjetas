import { expect, test } from '@playwright/test';
import { apiDelCorte7 } from '../datos/corte-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

/** Lo que queda de cada tabla con el panel al lado: el identificador, el estado y lo que decide. */
const CON_PANEL: Record<string, RegExp[]> = {
  errores: [/^Vale$/, /^Estado$/, /^Valor del liquidador/, /^Diferencia/],
  archivos: [/^Nombre$/, /^Estado$/, /^Monto$/],
  auditoria: [/^Número$/, /^Fecha y hora$/, /^Evento$/],
};

test.describe('Tablas y paginación (fase 3 de las mejoras del panel)', () => {
  for (const [nombre, columnas] of Object.entries(CON_PANEL)) {
    test(`CP-RNF070-265 ${nombre}: con el panel al lado queda lo que decide y ninguna columna se corta (M06, M16, M17)`, async ({ page }) => {
      const pantalla = PANTALLAS.find((una) => una.nombre === nombre)!;
      await conApiSintetica(page, pantalla.api());
      await page.setViewportSize({ width: 1440, height: 900 });
      await page.goto(pantalla.ruta);
      await pantalla.antes?.(page);
      await expect(page.locator('conc-panel-lateral aside')).toBeVisible();
      const caja = page.locator('.lista-con-panel .caja-tabla--larga');
      const cabeceras = caja.locator('thead th:visible').filter({ hasText: /\S/ });
      for (const ancho of [1440, 1366, 1280]) {
        await page.setViewportSize({ width: ancho, height: 900 });
        await expect(cabeceras).toHaveText(columnas);
        await expect.poll(() => caja.evaluate((nodo) => nodo.scrollWidth - nodo.clientWidth), { message: `a ${ancho} px` }).toBeLessThanOrEqual(0);
      }
      // Por debajo, el panel va encima y la tabla vuelve a tener todas sus columnas
      await page.setViewportSize({ width: 1024, height: 900 });
      await expect(caja.locator('thead .secundaria').first()).toBeVisible();
      // Al cerrarlo, también al lado
      await page.setViewportSize({ width: 1440, height: 900 });
      await page.keyboard.press('Escape');
      await expect(caja.locator('thead .secundaria').first()).toBeVisible();
    });
  }

  test('CP-RNF070-266 se ordena desde la cabecera, se salta de página y nada se desborda en estrecho (N08 y N09)', async ({ page }) => {
    const pedidas: URL[] = [];
    const api = apiDelCorte7();
    await conApiSintetica(page, api);
    const vales = api['GET /cortes/7/transacciones'] as { content: unknown[] };
    await page.route('**/api/v1/cortes/7/transacciones?**', async (ruta) => {
      const url = new URL(ruta.request().url());
      pedidas.push(url);
      const cuerpo = { ...vales, page: Number(url.searchParams.get('page')), size: 50, totalElements: 28534, totalPages: 571 };
      await ruta.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(cuerpo) });
    });
    await page.setViewportSize({ width: 1440, height: 700 });
    await page.goto('/cortes/7/vales?page=3');
    await expect(page.getByLabel('Ordenar por')).toBeHidden();
    await page.getByRole('button', { name: 'Lote', exact: true }).click();
    await expect(page).toHaveURL(/vales\?sort=lote,asc$/);
    await expect(page.getByRole('columnheader', { name: 'Lote' })).toHaveAttribute('aria-sort', 'ascending');

    const caja = page.locator('.caja-tabla--larga');
    await caja.evaluate((nodo) => nodo.scrollTo({ top: nodo.scrollHeight }));
    const campo = page.getByRole('textbox', { name: 'Ir a la página' });
    await campo.fill('9999');
    await campo.press('Enter');
    await expect(page).toHaveURL(/page=570/);
    await expect(campo).toHaveValue('571');
    expect(pedidas.at(-1)?.searchParams.get('sort')).toBe('lote,asc');
    await expect.poll(() => caja.evaluate((nodo) => nodo.scrollTop)).toBe(0);
    await expect(page.getByRole('button', { name: 'Última página' })).toHaveAttribute('aria-disabled', 'true');

    for (const ancho of [400, 320]) {
      await page.setViewportSize({ width: ancho, height: 800 });
      const paginas = page.getByRole('navigation', { name: 'Páginas de vales' });
      await expect.poll(() => paginas.evaluate((nodo) => nodo.scrollWidth - nodo.clientWidth), { message: `a ${ancho} px` }).toBeLessThanOrEqual(0);
      const rango = await paginas.locator('.rango').boundingBox();
      const siguiente = await paginas.getByRole('button', { name: 'Siguiente' }).boundingBox();
      expect(siguiente!.y).toBeGreaterThanOrEqual(rango!.y + rango!.height);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(ancho);
    }
  });

  /** La lista que pagina cada pantalla. */
  const PAGINADAS: Record<string, string> = {
    errores: '/cortes/7/errores',
    cruces: '/cortes/7/matches-debiles',
    sobrantes: '/sobrantes',
    historico: '/historico',
    auditoria: '/auditoria',
    exportables: '/exportables',
  };
  for (const [nombre, lista] of Object.entries(PAGINADAS)) {
    test(`CP-RNF070-267 ${nombre}: se eligen 50, 100 o 200 filas, van en la dirección y sobreviven a recargar (N10)`, async ({ page }) => {
      const pantalla = PANTALLAS.find((una) => una.nombre === nombre)!;
      const api = pantalla.api() as Record<string, unknown>;
      const tamanos: (string | null)[] = [];
      await conApiSintetica(page, api);
      await page.route(`**/api/v1${lista}?**`, async (ruta) => {
        const consulta = new URL(ruta.request().url()).searchParams;
        tamanos.push(consulta.get('size'));
        const size = Number(consulta.get('size'));
        const cuerpo = { ...(api[`GET ${lista}`] as object), page: 0, size, totalElements: 1000, totalPages: Math.ceil(1000 / size) };
        await ruta.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(cuerpo) });
      });
      await page.setViewportSize({ width: 1440, height: 900 });
      await page.goto(pantalla.ruta);
      const filas = page.getByLabel('Filas por página');
      await expect(filas).toHaveValue('50');
      await expect(filas.locator('option')).toHaveText(['50', '100', '200']);
      await filas.selectOption('200');
      await expect(page).toHaveURL(/size=200/);
      await expect.poll(() => tamanos).toContain('200');
      await page.reload();
      await expect(filas).toHaveValue('200');
    });
  }
});
