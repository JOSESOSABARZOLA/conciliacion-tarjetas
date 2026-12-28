import { expect, test } from '@playwright/test';
import { apiDeLosCortes } from '../datos/cortes-de-ejemplo';
import { CORRIDA_15 } from '../datos/corte-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Cortes y corridas (rediseño, plan §7)', () => {
  test('CP-RNF070-18 el liquidador se elige con botones y si un corte no se puede preparar, se dice por qué bajo sus archivos', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCortes());
    await page.goto('/corridas');

    const liquidadores = page.getByRole('group', { name: 'Liquidador' });
    await expect(liquidadores.getByRole('button', { name: 'Liquidador A' })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByRole('heading', { name: 'Cortes de Liquidador A' })).toBeVisible();

    const filas = page.locator('tbody tr');
    await expect(filas).toHaveCount(3);
    await expect(filas.nth(0).getByRole('button', { name: 'Preparar' })).toBeEnabled();
    // M12: la acción y su menú, en el mismo lugar en todas las filas
    await expect(filas.nth(1).getByRole('cell').nth(1)).toContainText('Sin archivos nuevos que preparar');
    for (const fila of [filas.nth(1), filas.nth(2)]) {
      await expect(fila.getByRole('button', { name: 'Preparar' })).toHaveCount(0);
      await expect(fila.getByRole('link', { name: /^Ver corte/ })).toBeVisible();
    }
    const menus = page.getByRole('button', { name: /^Más acciones del corte/ });
    await expect(menus).toHaveCount(3);
    const lugares = await menus.evaluateAll((botones) => botones.map((boton) => Math.round(boton.getBoundingClientRect().x)));
    expect(new Set(lugares).size).toBe(1);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-194 a 390 px, «Acciones» abre la hoja inferior y la acción elegida se hace al cerrarla (M-06)', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCortes());
    await page.goto('/corridas');

    const disparador = page.getByRole('button', { name: /acciones del corte del 12 al 16-nov-2026/ });
    await disparador.click();
    const hoja = page.getByRole('dialog', { name: /^Más acciones del corte del 12 al 16-nov-2026/ });
    await expect(hoja.getByRole('heading', { level: 2 })).toContainText('Más acciones del corte del 12 al 16-nov-2026');
    await expect(page.getByRole('menuitem')).toHaveCount(0);
    await hoja.getByRole('button', { name: 'Ver resultado' }).click();
    await expect(hoja).toHaveCount(0);
    await expect(page.getByRole('region', { name: 'Corrida 15' })).toContainText('La ecuación de control cuadra');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF075-9 el resultado de la corrida muestra los términos de la ecuación tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCortes());
    await page.goto('/corridas');

    await page.getByRole('button', { name: /acciones del corte del 12 al 16-nov-2026/ }).click();
    await page.getByRole('menuitem', { name: 'Ver resultado' }).click();
    const resultado = page.getByRole('region', { name: 'Corrida 15' });
    await expect(resultado).toContainText('La ecuación de control cuadra');
    await expect(resultado.locator('tbody tr').first()).toContainText('5');
    await expect(resultado).toContainText('USD 4.910,44');
    await expect(resultado).toContainText('19 vales');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-33 la tabla de cortes va primero; una preparación en curso se ve en su tarjeta, con el corte, encima de la tabla', async ({
    page,
  }) => {
    const enCurso = { ...CORRIDA_15, id: 16, tipo: 'PREPARACION', estado: 'EN_EJECUCION', finalizadaAt: null, resultados: null, montos: null, pctCruce: null, insumos: [] };
    const { sinRespuesta } = await conApiSintetica(page, {
      ...apiDeLosCortes(),
      'POST /corridas': { estado: 202, cuerpo: { corridaId: 16, estado: 'EN_EJECUCION' } },
      'GET /corridas/16': enCurso,
      // El avance lo da el servicio común (UX-04 UXT-08)
      'GET /corridas/16/progreso': {
        corridaId: 16, estado: 'EN_EJECUCION', paso: 'LECTURA', pasoEtiqueta: 'Lectura de los archivos', procesados: 1, total: 2,
        porcentaje: 50, etaSegundos: null, iniciadaAt: '2026-11-18T09:00:00-05:00', actualizadoAt: '2026-11-18T09:00:02-05:00',
        error: null, enCola: false, posicionEnCola: null, corriendo: null,
      },
    });
    await page.goto('/corridas');
    const titulos = page.getByRole('main').getByRole('heading', { level: 2 });
    await expect(titulos.first()).toHaveText('Cortes de Liquidador A');
    await expect(page.locator('tbody tr').first().getByRole('link')).toHaveAttribute('href', '/cortes/8');

    await page.locator('tbody tr').first().getByRole('button', { name: 'Preparar' }).click();
    const tarjeta = page.getByRole('region', { name: /Preparando el corte del 19 al 23-nov-2026/ });
    await expect(tarjeta).toBeVisible();
    await expect(tarjeta.getByRole('progressbar', { name: 'Corrida en curso' })).toBeVisible();
    await expect(tarjeta).toContainText('Lectura de los archivos: 1 de 2 · 50 %');
    const arriba = await tarjeta.boundingBox();
    const tabla = await page.getByRole('region', { name: 'Cortes de Liquidador A' }).boundingBox();
    expect(arriba!.y).toBeLessThan(tabla!.y);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-19 a 400 px la pantalla no se desplaza a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLosCortes());
    await page.goto('/corridas');
    await expect(page.locator('tbody tr')).toHaveCount(3);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-RNF070-216 a 390 px, la hoja de «Acciones» lleva asa, título, «Cerrar», esquinas redondeadas y el foco en la primera opción (F16, AP-476)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const { sinRespuesta } = await conApiSintetica(page, apiDeLosCortes());
    await page.goto('/corridas');

    const disparador = page.getByRole('button', { name: /^Más acciones del? / }).first();
    await disparador.click();
    const hoja = page.locator('conc-hoja-de-acciones');
    await expect(hoja.getByRole('heading', { level: 2 })).toHaveText(/^Más acciones del? /);
    await expect(hoja.locator('.asa')).toBeVisible();
    await expect(hoja.locator('.lista button:not([disabled])').first()).toBeFocused();
    const radio = await page.locator('.hoja-de-acciones .mat-bottom-sheet-container').evaluate((caja) => getComputedStyle(caja).borderTopLeftRadius);
    expect(radio).toBe('12px');
    await hoja.getByRole('button', { name: 'Cerrar' }).click();
    await expect(hoja).toHaveCount(0);
    await expect(disparador).toBeFocused();
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-226 «Ver resultado» lleva el foco y la vista al título de la corrida, desde el menú y desde la hoja (F46, AP-485)', async ({
    page,
  }) => {
    for (const [ancho, alto] of [[1440, 900], [390, 844]]) {
      await page.setViewportSize({ width: ancho, height: alto });
      const { sinRespuesta } = await conApiSintetica(page, apiDeLosCortes());
      await page.goto('/corridas');
      await page.getByRole('button', { name: /acciones del corte del 12 al 16-nov-2026/ }).click();
      if (ancho < 720) {
        await page.locator('conc-hoja-de-acciones').getByRole('button', { name: 'Ver resultado' }).click();
      } else {
        await page.getByRole('menuitem', { name: 'Ver resultado' }).click();
      }
      const titulo = page.getByRole('heading', { level: 2, name: 'Corrida 15' });
      await expect(titulo, `a ${ancho} px`).toBeFocused();
      await expect(titulo).toBeInViewport();
      await expect(page.locator('conc-resultado-de-corrida > section')).not.toHaveAttribute('aria-live');
      expect(sinRespuesta).toEqual([]);
    }
  });
});

