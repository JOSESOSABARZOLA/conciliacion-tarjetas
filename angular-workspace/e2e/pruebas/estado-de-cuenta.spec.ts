import { expect, test } from '@playwright/test';
import { apiDelCorte7EnLaEtapa } from '../datos/corte-de-ejemplo';
import { apiDelEstadoDeCuenta7, ESTADO_DE_CUENTA_7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Estado de cuenta (rediseño, plan §7)', () => {
  // Reescrita para el diseño actual con la misma intención (AP-425): el control y los grupos con las cifras del backend
  test('CP-RNF075-4 el control y los grupos por resultado muestran las cifras del backend, y una diferencia que no cuadra lo dice en texto', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');

    const control = page.getByRole('region', { name: 'Control del corte' });
    await expect(control.locator('.cifras .valor')).toHaveText(['USD 3.840,25', 'USD 1.500,00', /USD −2\.340,25\s+de menos/]);
    await expect(control.locator('.veredicto')).toContainText('No cuadra');
    // La diferencia que no cuadra, destacada y dicha en texto, no solo en color
    await expect(control.locator('.cifra').nth(2)).toHaveClass(/destacada/);
    // Los créditos sin liquidación, con el conteo y el monto del resumen, en su plegable (iteración 2, 1.12)
    await expect(page.locator('details.creditos summary')).toContainText('1 crédito · USD 150,00');

    const grupos = page.getByRole('group', { name: 'Filtrar las liquidaciones' });
    await expect(grupos.getByRole('button', { name: /Cuadra/ })).toContainText('2');
    await grupos.getByRole('button', { name: /Falta el pago/ }).click();
    await expect(grupos.getByRole('button', { name: /Falta el pago/ })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByRole('table', { name: 'Liquidaciones del corte frente al estado de cuenta' }).locator('tbody tr')).toHaveCount(1);
    await expect(page).toHaveURL(/resultado=ROJO/);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-112 tras confirmar una liquidación, el foco sigue en la tabla y no vuelve al principio (UXA-03; UXK-12)', async ({ page }) => {
    const propuesta = {
      ...ESTADO_DE_CUENTA_7.liquidaciones[0],
      liquidacionId: 90,
      numeroLiquidacion: '55590001',
      resultado: 'PROPUESTA' as const,
      cruceBancarioId: 390,
    };
    const otra = { ...propuesta, liquidacionId: 91, numeroLiquidacion: '55590002', cruceBancarioId: 391 };
    const conPropuestas = (...liquidaciones: (typeof propuesta)[]) => ({
      ...ESTADO_DE_CUENTA_7,
      resumen: { ...ESTADO_DE_CUENTA_7.resumen, propuestas: liquidaciones.length },
      liquidaciones: [...liquidaciones, ...ESTADO_DE_CUENTA_7.liquidaciones],
    });
    let confirmada = false;
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.route('**/api/v1/cortes/7/estado-cuenta', (ruta) =>
      ruta.fulfill({
        contentType: 'application/json',
        body: JSON.stringify(confirmada ? conPropuestas(otra) : conPropuestas(propuesta, otra)),
      }),
    );
    await page.route('**/api/v1/cruces-bancarios/390/confirmar', (ruta) => {
      confirmada = true;
      return ruta.fulfill({ contentType: 'application/json', body: JSON.stringify({ ...propuesta, resultado: 'CONFIRMADA' }) });
    });
    await page.goto('/cortes/7/estado-cuenta');

    const tabla = page.getByRole('table', { name: 'Liquidaciones del corte frente al estado de cuenta' });
    await tabla.locator('tr[data-liquidacion="90"]').getByRole('button', { name: 'Confirmar' }).focus();
    await page.keyboard.press('Enter');
    await expect.poll(() => confirmada).toBe(true);
    // La confirmada sale de «Por confirmar»: el foco pasa a la que ocupa su lugar, no al principio de la página
    await expect(tabla.locator('tr[data-liquidacion="91"]').getByRole('button', { name: 'Confirmar' })).toBeFocused();
  });

  test('CP-RNF070-10 a 400 px el estado de cuenta no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    await expect(page.locator('.cifras > .cifra')).toHaveCount(3);

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-RNF070-233 a 1440 px lo que decide se ve sin desplazar la tabla, y todas las filas miden lo mismo (F24, AP-489)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    const tabla = page.getByRole('table', { name: 'Liquidaciones del corte frente al estado de cuenta' });
    const caja = await page.locator('.caja-tabla--larga').boundingBox();
    for (const columna of ['Liquidación', 'Valor a pagar (USD)', 'Acreditado (USD)', 'Diferencia (USD)', 'Resultado']) {
      const encabezado = await tabla.getByRole('columnheader', { name: columna, exact: true }).boundingBox();
      expect(caja && encabezado && encabezado.x + encabezado.width, columna).toBeLessThanOrEqual((caja?.x ?? 0) + (caja?.width ?? 0));
    }
    const altos = await tabla.locator('tr[data-liquidacion]').evaluateAll((filas) => filas.map((fila) => fila.getBoundingClientRect().height));
    expect(Math.max(...altos) - Math.min(...altos)).toBeLessThanOrEqual(1);
  });

  test('CP-RNF070-234 la liquidación se abre en el panel lateral, el pago se elige dentro de él, sin una ventana encima, y el foco vuelve a su número (UXM-25; M07)', async ({
    page,
  }) => {
    for (const ancho of [1440, 1280, 390]) {
      await page.setViewportSize({ width: ancho, height: 900 });
      await conApiSintetica(page, apiDelEstadoDeCuenta7());
      await page.goto('/cortes/7/estado-cuenta');
      const numero = page.locator('tr[data-liquidacion="3"]').getByRole('button', { name: '84639822: ver la liquidación y su movimiento' });
      await numero.click();
      const panel = page.locator('conc-panel-lateral aside');
      await expect(panel).toContainText('Créditos posibles');
      await expect(panel.getByRole('button', { name: 'Cerrar la liquidación' })).toBeFocused();

      await panel.getByRole('button', { name: 'Elegir el pago' }).click();
      const paso = panel.getByRole('group', { name: 'Elegir el pago' });
      await expect(paso.getByRole('table')).toContainText('DOC-SINT-091');
      await expect(paso.getByRole('checkbox').first()).toBeFocused();
      // El monto, que es lo que decide, se ve sin desplazar la tabla del paso ni la de la lista
      for (const caja of await page.locator(ancho >= 1280 ? '.lista-con-panel .caja-tabla' : 'conc-elegir-el-pago .caja-tabla').all()) {
        expect(await caja.evaluate((una) => una.scrollWidth - una.clientWidth), `a ${ancho} px`).toBeLessThanOrEqual(0);
      }
      await expect(paso.getByRole('button', { name: 'Elegir como pago' })).toBeInViewport({ ratio: 1 });
      // Encima, un solo modal: el panel
      await expect(page.locator('[aria-modal="true"]')).toHaveCount(ancho >= 1280 ? 0 : 1);
      await page.keyboard.press('Escape');
      await expect(paso).toHaveCount(0);
      await expect(panel.getByRole('button', { name: 'Elegir el pago' })).toBeFocused();
      await page.keyboard.press('Escape');
      await expect(panel).toHaveCount(0);
      await expect(numero).toBeFocused();
    }
  });

  test('CP-RNF070-330 «Falta el pago» dice qué hacer desde su fila y lleva a Carga de archivos (F6 del cierre)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta?resultado=ROJO');
    await page.getByRole('button', { name: 'Ver qué hacer: liquidación 20700846' }).click();
    const panel = page.locator('conc-panel-lateral aside');
    await expect(panel).toContainText('Falta el pago de esta liquidación');
    await panel.getByRole('link', { name: 'Ir a Carga de archivos' }).click();
    await expect(page).toHaveURL(/\/carga$/);
  });

  test('CP-RNF070-252 ninguna cifra del control se sale de su tarjeta, a ningún ancho (M03)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    const control = page.getByRole('region', { name: 'Control del corte' });
    await expect(control).toContainText('de menos');
    for (const ancho of [1920, 1440, 1366, 1280, 1100, 1024, 720, 400, 320]) {
      await page.setViewportSize({ width: ancho, height: 900 });
      // Con espera: tras cambiar el ancho, el menú y las cuadrículas aún se están recolocando
      const fuera = () => control.evaluate((seccion) => {
        const derecha = seccion.getBoundingClientRect().right;
        return Array.from(seccion.querySelectorAll('.cifra')).flatMap((cifra) => {
          const limite = Math.min(derecha, cifra.getBoundingClientRect().right) + 0.5;
          return Array.from(cifra.querySelectorAll('*'))
            .filter((parte) => parte.getBoundingClientRect().right > limite)
            .map((parte) => parte.textContent?.trim());
        });
      });
      await expect.poll(fuera, { message: `a ${ancho} px` }).toEqual([]);
    }
  });

  test('CP-RNF070-253 a 1440 px ningún resultado se corta: la tabla usa la etiqueta corta y el panel, la completa (M05)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');
    const fila = page.locator('tr[data-liquidacion]').filter({ hasText: '31155720' });
    await expect(fila.locator('conc-estado').first()).toHaveText('Se paga el mes siguiente');
    const acciones = await page.locator('thead .fija-al-final').boundingBox();
    // El resultado es el primer estado de la fila; el semáforo va después y se desplaza (regla 4)
    for (const una of await page.locator('tr[data-liquidacion]').all()) {
      const caja = await una.locator('conc-estado .estado').first().boundingBox();
      expect(caja && caja.x + caja.width).toBeLessThanOrEqual(acciones!.x);
    }
    await fila.getByRole('button', { name: /ver la liquidación/ }).click();
    await expect(page.locator('conc-panel-lateral aside')).toContainText('Pendiente legítimo: se paga el mes siguiente');
  });

  test('CP-RNF070-218 con la etapa 2 lista, «Ir a conciliar» va en su grupo, separado del párrafo, y el acento mide 3 px (F21 y F36, AP-476)', async ({
    page,
  }) => {
    for (const ancho of [1440, 390]) {
      await page.setViewportSize({ width: ancho, height: 900 });
      // Sin conciliar todavía: ya conciliado y con una por revisar, no se ofrece (F1 del cierre)
      await conApiSintetica(page, { ...apiDelEstadoDeCuenta7(), 'GET /cortes/7': apiDelCorte7EnLaEtapa(3)['GET /cortes/7'] });
      await page.goto('/cortes/7/estado-cuenta');
      const etapa = page.locator('.etapa-banco');
      const ir = etapa.locator('.acciones-de-etapa').getByRole('link', { name: 'Ir a conciliar con las cuentas por cobrar' });
      await expect(ir).toBeVisible();
      const parrafo = await etapa.locator('p').first().boundingBox();
      const boton = await ir.boundingBox();
      expect(boton && parrafo && boton.y - (parrafo.y + parrafo.height), `a ${ancho} px`).toBeGreaterThanOrEqual(8);
      // El texto, si parte en dos líneas, cabe en el botón: crece con él
      expect(
        await ir.evaluate((enlace) => (enlace.querySelector('.mdc-button__label') as HTMLElement).offsetHeight <= enlace.clientHeight),
      ).toBe(true);
      expect(await etapa.evaluate((seccion) => getComputedStyle(seccion).borderLeftWidth)).toBe('3px');
    }
  });
});
