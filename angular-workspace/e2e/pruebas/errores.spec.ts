import { expect, test } from '@playwright/test';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Errores (rediseño, plan §7)', () => {
  test('CP-RNF075-5 cada motivo muestra su cantidad y su importe tal como llegan del backend', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    // Los motivos como tarjetas de filtro (UXC-27): la cantidad y el importe del servidor
    const motivos = page.getByRole('group', { name: 'Filtrar los errores por motivo' }).getByRole('button');
    await expect(motivos).toHaveCount(2);
    await expect(motivos.nth(0).locator('.cantidad')).toHaveText('3');
    await expect(motivos.nth(0).locator('.monto')).toHaveText('USD 1.041,06');
    await expect(motivos.nth(1).locator('.cantidad')).toHaveText('1');
    await expect(motivos.nth(1).locator('.monto')).toHaveText('USD 295,40');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-11 en pantalla ancha el rastro se abre al lado de la lista con el foco en «Cerrar» (AP-476) y Esc lo cierra devolviendo el foco', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    const verRastro = page.getByRole('button', { name: '916583: ver el rastro del error' });
    await verRastro.click();
    const panel = page.getByRole('region', { name: 'Rastro del error Vale 916583 · Valor distinto en el ERP' });
    await expect(panel).toBeVisible();
    // Al abrirse, el foco va a su botón de cerrar, como en las ventanas (F14, AP-476)
    await expect(panel.getByRole('button', { name: 'Cerrar el rastro' })).toBeFocused();
    await expect(panel).toContainText('LIQ-SINT-A-1117.XLS');
    await expect(page.getByRole('table', { name: /errores$/ })).toBeVisible();

    await page.keyboard.press('Escape');
    await expect(panel).toHaveCount(0);
    await expect(verRastro).toBeFocused();
  });

  test('CP-RNF070-12 a 400 px el rastro se abre encima, como diálogo, y la página no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    await page.getByRole('button', { name: '916583: ver el rastro del error' }).click();
    const dialogo = page.getByRole('dialog', { name: 'Rastro del error Vale 916583 · Valor distinto en el ERP' });
    await expect(dialogo).toBeVisible();
    await expect(dialogo).toHaveAttribute('aria-modal', 'true');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-RNF070-119 el motivo y el estado elegidos sobreviven a recargar la página (UXD-24)', async ({ page }) => {
    const pedidas: string[] = [];
    page.on('request', (peticion) => {
      if (peticion.url().includes('/api/v1/cortes/7/errores?')) {
        pedidas.push(peticion.url());
      }
    });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/cortes/7/errores');

    const motivos = page.getByRole('group', { name: 'Filtrar los errores por motivo' });
    await motivos.getByRole('button', { name: /Sin registro contable/ }).click();
    await expect(page).toHaveURL(/motivo=SIN_REGISTRO/);
    await page.reload();
    await expect(motivos.getByRole('button', { name: /Sin registro contable/ })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByRole('heading', { name: 'Errores: Sin registro contable' })).toBeVisible();
    expect(pedidas.at(-1)).toContain('motivo=SIN_REGISTRO');
  });

  test('CP-RNF070-120 desde 1280 px el rastro va al lado de la lista, sin taparla (UXS-08)', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/cortes/7/errores');

    await page.getByRole('button', { name: '916583: ver el rastro del error' }).click();
    const panel = page.getByRole('region', { name: 'Rastro del error Vale 916583 · Valor distinto en el ERP' });
    await expect(panel).toBeVisible();
    // El rastro empieza donde termina la lista: están uno al lado del otro, no encima
    const lista = await page.getByRole('region', { name: 'Todos los errores' }).boundingBox();
    const rastro = await panel.boundingBox();
    expect(rastro!.x).toBeGreaterThanOrEqual(lista!.x + lista!.width - 1);
    await expect(panel).not.toHaveAttribute('aria-modal', 'true');
  });
  test('CP-RNF070-144 al llegar con el rastro abierto desde la dirección, el foco va a su «Cerrar» (AP-476) y, al cerrarlo, al título de la pantalla (UXQ-04)', async ({
    page,
  }) => {
    await conApiSintetica(page, apiDeLosErrores7());
    // Se llega desde otra pantalla, como desde «Ir al error» del vale: en la primera carga el foco no se mueve (UXK-13)
    await page.goto('/no-existe');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await page.evaluate(() => {
      history.pushState({}, '', '/cortes/7/errores?rastro=1');
      dispatchEvent(new PopStateEvent('popstate', { state: {} }));
    });

    const panel = page.getByRole('region', { name: /^Rastro del error/ });
    const cerrar = panel.getByRole('button', { name: 'Cerrar el rastro' });
    await expect(cerrar).toBeFocused();
    await page.waitForTimeout(500);
    await expect(cerrar, 'el foco no vuelve al título después').toBeFocused();

    await page.keyboard.press('Escape');
    await expect(panel).toBeHidden();
    await expect(page.getByRole('heading', { level: 1, name: /^Errores/ })).toBeFocused();
  });

  test('CP-RNF075-14 los importes de las frases del backend se ven con el formato del panel, en la lista y en el rastro (UXQ-07)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7?rastro=1');

    // La frase llega como «… vale por 197.23 … El vale es de 192.73.»
    const fila = page.locator('tbody tr').first();
    await expect(fila).toContainText('El ERP tiene el mismo lote y vale por USD 197,23 (asiento AS-SINT-00090). El vale es de USD 192,73.');
    const rastro = page.getByRole('region', { name: /^Rastro del error/ });
    await expect(rastro).toContainText('vale por USD 197,23');
    await expect(page.locator('main')).not.toContainText('197.23');
  });

  test('CP-RNF070-199 por debajo de 1280 px el rastro encima ocupa el alto de la ventana y se desplaza hasta su final (F1, AP-476)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1024, height: 700 });
    await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    await page.getByRole('button', { name: '916583: ver el rastro del error' }).click();
    const rastro = page.getByRole('dialog', { name: 'Rastro del error Vale 916583 · Valor distinto en el ERP' });
    await expect(rastro).toBeVisible();
    const caja = await rastro.boundingBox();
    expect(caja?.y).toBe(0);
    expect(caja?.height).toBe(700);
    // El contenido es más alto que la ventana: el panel se desplaza por dentro, no la página de detrás
    expect(await rastro.evaluate((panel) => panel.scrollHeight > panel.clientHeight)).toBe(true);
    // El último elemento del contenido, el más profundo: el de abajo del todo
    const ultimo = rastro.locator('.cuerpo *').last();
    await expect(ultimo).not.toBeInViewport();
    await rastro.hover();
    await page.mouse.wheel(0, 5000);
    await expect(ultimo).toBeInViewport();
  });

  test('CP-RNF070-212 la tabla financiera de Errores lleva filas de 40 px y el diagnóstico en una línea, sin partir celdas (F5, AP-476)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    const filas = page.locator('section.lista table tbody tr');
    await expect(filas.first()).toBeVisible();
    for (const alto of await filas.evaluateAll((todas) => todas.map((fila) => fila.getBoundingClientRect().height))) {
      // 40 px y la línea del separador
      expect(alto).toBeLessThanOrEqual(41);
    }
    const diagnostico = filas.first().locator('.recortado.motivo-y-diagnostico');
    const medidas = await diagnostico.evaluate((bloque) => ({
      alto: bloque.getBoundingClientRect().height,
      puntos: getComputedStyle(bloque).textOverflow,
    }));
    // Una sola línea del cuerpo (20 px), no dos ni tres
    expect(medidas.alto).toBeLessThan(28);
    expect(medidas.puntos).toBe('ellipsis');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-222 a 1440 px, el vale abre el rastro sin desplazarse a lo ancho y el estado va a su lado (F39 y F5, AP-485)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    const caja = await page.locator('section.lista .caja-tabla').boundingBox();
    const primera = page.locator('section.lista table tbody tr').first();
    const vale = primera.getByRole('button', { name: '916583: ver el rastro del error' });
    await expect(vale).toHaveText('916583');
    // El nombre empieza por el texto visible (UXQ-02, WCAG 2.5.3)
    expect((await vale.getAttribute('aria-label'))?.startsWith((await vale.innerText()).trim())).toBe(true);
    const estado = await primera.locator('conc-estado').boundingBox();
    for (const dentro of [await vale.boundingBox(), estado]) {
      expect(dentro && caja && dentro.x + dentro.width).toBeLessThanOrEqual((caja?.x ?? 0) + (caja?.width ?? 0));
    }
    await expect(page.getByRole('columnheader', { name: 'Motivo y diagnóstico' })).toBeVisible();
    await vale.click();
    await expect(page.getByRole('region', { name: /^Rastro del error Vale 916583/ })).toBeVisible();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-223 a 1440 × 900, el rastro al lado entra entero en la vista, con su pie y sus acciones (F38, AP-485)', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosErrores7());
    await page.goto('/errores/7');

    await page.getByRole('button', { name: '916583: ver el rastro del error' }).click();
    const rastro = page.getByRole('region', { name: /^Rastro del error/ });
    await expect(rastro.getByRole('button', { name: 'Cerrar el rastro' })).toBeFocused();
    await expect(rastro.locator('footer.pie')).toBeInViewport({ ratio: 1 });
    await expect(rastro.getByRole('link', { name: 'Ver vale' })).toBeInViewport();
    expect(sinRespuesta).toEqual([]);
  });
});

