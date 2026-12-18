import { expect, test } from '@playwright/test';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Tablero (rediseño, plan §7)', () => {
  test('CP-RNF075-7 la salud del cruce y las tareas muestran las cifras del backend, sin tarjetas de cifra (D4)', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');

    const salud = page.getByRole('region', { name: 'Salud del cruce por liquidador' });
    await expect(salud.locator('tbody tr')).toHaveCount(5);
    await expect(salud.locator('.cifra-cruce')).toHaveText(['26,32 %', '100,00 %', '96,20 %', '88,40 %']);
    await expect(page.locator('conc-tarjeta-de-cifra')).toHaveCount(0);

    const tareas = page.getByRole('region', { name: 'Qué requiere acción' }).getByRole('listitem');
    await expect(tareas).toHaveCount(5);
    await expect(tareas.first()).toContainText('12 errores por corregir');
    // El corte por sus fechas, no por su número interno (UXA-28)
    await expect(tareas.first()).toContainText('Liquidador D · corte del 11 al 17-nov-2026');
    await expect(tareas.first()).not.toContainText('corte 10');
    expect(sinRespuesta).toEqual([]);
  });
});
