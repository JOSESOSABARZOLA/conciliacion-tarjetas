import { expect, test } from '@playwright/test';
import { apiDelCorte7, apiDelCorte7EnCola, apiDelCorte7EnLaEtapa, EtapaDelCorte7 } from '../datos/corte-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Corte (rediseño, plan §7)', () => {
  test('CP-RNF075-3 las etapas y la composición muestran las cifras del backend tal como llegan', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');

    // Sin tarjetas de cifra (F8 de la crítica 2): el cruce va en su etapa; los vales y lo declarado, en la ecuación
    await expect(page.locator('conc-tarjeta-de-cifra')).toHaveCount(0);
    const etapas = page.getByRole('region', { name: 'Etapas del corte' }).locator('conc-pasos li');
    await expect(etapas.nth(2)).toContainText('Conciliado · 26,32 %');
    // En la etapa 4 la lista para cerrar es el paso actual (F3, AP-454)
    const cierre = page.getByRole('list', { name: 'Cerrar el corte' });
    await expect(cierre).toContainText('4 por resolver');
    // Los débiles son los de ahora (checklistCierre), sin el importe de la corrida (AP-327)
    await expect(cierre).toContainText('2 por confirmar');

    const composicion = page.locator('conc-balance-de-la-corrida');
    // De qué corrida son las cifras: la última completada es un reproceso (F4, AP-454)
    await expect(composicion.locator('.de-la-corrida')).toContainText('Corrida 15 · Reproceso · terminada el');
    // Celda por celda y solo lo visible: el conteo bajo el nombre es el de pantalla estrecha (F21)
    await expect(composicion.locator('tfoot tr > *')).toHaveText(['Total declarado', '19', 'USD 4.910,44'], { useInnerText: true });
    await expect(composicion.locator('tbody tr')).toHaveCount(5);
    // La ecuación de control con la diferencia en su celda; cuadrar no es estar listo para cerrar (F5, AP-454)
    const ecuacion = composicion.getByRole('region', { name: 'Ecuación de control' });
    await expect(ecuacion).toContainText('Cuadra al centavo');
    await expect(ecuacion).toContainText('Diferencia contra lo declarado');
    await expect(ecuacion).toContainText('USD 4.910,44');
    await expect(ecuacion).toContainText('19 vales');
    await expect(composicion.getByRole('note')).toHaveText('Cuadrar no es estar listo para cerrar: el corte aún tiene pendientes.');

    // Los vales, en su pestaña (UXD-20)
    await page.getByRole('navigation', { name: 'Pantallas del corte' }).getByRole('link', { name: 'Vales', exact: true }).click();
    await expect(page).toHaveURL(/\/cortes\/7\/vales$/);
    await expect(page.getByRole('table', { name: 'Vales del corte (7)' }).locator('tbody tr')).toHaveCount(7);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-180 una categoría de la composición lleva a sus vales, filtrados por su estado (F11 de la crítica 2)', async ({ page }) => {
    await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');

    await page.locator('conc-balance-de-la-corrida').getByRole('link', { name: /^Conciliado\s*,/ }).click();
    await expect(page).toHaveURL(/\/cortes\/7\/vales\?estado=CONCILIADA$/);
    await expect(page.getByRole('button', { name: /^Estado: Conciliado, quitar este filtro$/ })).toBeVisible();
  });

  test('CP-RNF070-8 las etapas dicen su estado en texto y el cierre no cuenta condiciones', async ({ page }) => {
    await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');

    const etapas = page.getByRole('region', { name: 'Etapas del corte' }).locator('conc-pasos li');
    await expect(etapas).toHaveCount(4);
    await expect(etapas.nth(0)).toContainText('Lista: 1. Preparar');
    await expect(etapas.nth(3)).toContainText('Paso actual: 4. Cerrar el corte');
    await expect(etapas.nth(3)).toHaveAttribute('aria-current', 'step');
    await expect(page.getByRole('list', { name: 'Cerrar el corte' })).not.toContainText(' de 6');
  });

  test('CP-RNF070-9 a 400 px el corte no se desplaza a lo ancho: las tablas se desplazan dentro de su caja', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');
    await expect(page.locator('conc-balance-de-la-corrida conc-barra-de-composicion')).toBeVisible();

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  // AP-325: una sola acción principal, la del paso actual; el corte cerrado no tiene ninguna
  const PRINCIPAL: [EtapaDelCorte7, string | null][] = [
    [1, 'Preparar el corte'],
    [2, 'Ir al estado de cuenta'],
    [3, 'Conciliar con las cuentas por cobrar'],
    // El cierre lleva al primer pendiente de su lista (F3, AP-454), que es el banco (F7 de la crítica 2)
    [4, 'Ir al estado de cuenta'],
    ['cerrado', null],
  ];
  for (const [etapa, accion] of PRINCIPAL) {
    test(`CP-019-01-21 en la etapa ${etapa}, la única acción principal es ${accion ?? 'ninguna'}, también a 400 px`, async ({ page }) => {
      const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7EnLaEtapa(etapa));
      await page.goto('/cortes/7');
      const tarjeta = page.getByRole('region', { name: 'Etapas del corte' });
      await expect(tarjeta.locator('conc-pasos li')).toHaveCount(4);

      const principales = page.locator('[mat-flat-button]');
      await expect(principales).toHaveCount(accion === null ? 0 : 1);
      if (accion !== null) {
        await expect(principales).toHaveText(accion);
        await expect(tarjeta.locator('.paso-actual [mat-flat-button]')).toBeVisible();
      }
      await page.setViewportSize({ width: 400, height: 800 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
      expect(sinRespuesta).toEqual([]);
    });
  }

  test('CP-003-03-12 un corte con archivos rechazados avisa arriba de que está incompleto y deja el botón de la etapa, también a 400 px (AP-407)', async ({
    page,
  }) => {
    const api = apiDelCorte7EnLaEtapa(3);
    const archivosRechazados = [
      { id: 42, nombre: 'sintetico-visa.xls', motivo: 'El total de un bloque no cuadra con su detalle' },
    ];
    await conApiSintetica(page, { ...api, 'GET /cortes/7': { ...api['GET /cortes/7'], archivosRechazados } });
    await page.goto('/cortes/7');

    const aviso = page.getByRole('alert');
    await expect(aviso).toContainText('Corte incompleto: falta 1 archivo que se rechazó');
    await expect(aviso).toContainText('sintetico-visa.xls');
    await expect(page.locator('.paso-actual [mat-flat-button]')).toHaveText('Conciliar con las cuentas por cobrar');
    await page.setViewportSize({ width: 400, height: 800 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);
  });

  test('CP-026-01-10 la conciliación que espera su turno dice la posición y cuántas corren, tal como llegan del backend (AP-391)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelCorte7EnCola());
    await page.goto('/cortes/7');

    const avance = page.locator('.paso-actual [aria-labelledby="titulo-avance"]');
    await expect(avance).toContainText('En cola: posición 3. Corren 7 corridas; la suya empieza en cuanto termine una.');
    await expect(avance.locator('mat-progress-bar')).toHaveCount(0);
    // El lector de pantalla oye que espera su turno, una vez, y no cada sondeo (F23, AP-454)
    await expect(avance).not.toHaveAttribute('aria-live');
    await expect(page.getByRole('status').filter({ hasText: 'espera su turno' })).toHaveText('Conciliación en curso: espera su turno.');
    await expect(page.locator('[mat-flat-button]')).toHaveCount(0);
    expect(sinRespuesta).toEqual([]);
  });
});
