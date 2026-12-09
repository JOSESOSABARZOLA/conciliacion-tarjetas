import { expect, test } from '@playwright/test';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Marco del panel (rediseño, plan §5)', () => {
  test('CP-RNF070-6 en pantalla ancha el menú lateral está a la vista, con el logotipo y el usuario con su rol', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');

    const menu = page.getByRole('navigation', { name: 'Principal' });
    await expect(menu.getByRole('link', { name: 'Resumen' })).toHaveAttribute('aria-current', 'page');
    await expect(page.getByRole('img', { name: 'Veris' })).toBeVisible();
    await expect(page.locator('.barra .usuario')).toHaveText('Ana Analista · Analista');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-7 a 400 px la página no se desplaza a lo ancho y el menú se abre con su botón', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');

    const boton = page.getByRole('button', { name: 'Mostrar u ocultar el menú' });
    await expect(boton).toHaveAttribute('aria-expanded', 'false');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(400);

    await boton.click();
    await expect(page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Cortes y corridas' })).toBeVisible();
  });

  test('CP-RNF070-40 las pantallas de datos usan hasta 1600 px y las demás siguen en 1240; a 1366 y 400 px nada se sale', async ({
    page,
  }) => {
    const anchoDelContenido = (): Promise<number> =>
      page.locator('main.contenido').evaluate((contenido) => contenido.getBoundingClientRect().width);
    const desbordaALoAncho = (): Promise<boolean> =>
      page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
    await conApiSintetica(page, { ...apiDelTablero(), ...apiDelEstadoDeCuenta7() });

    await page.setViewportSize({ width: 1920, height: 1000 });
    await page.goto('/cortes/7/estado-cuenta');
    await expect(page.getByRole('heading', { level: 1 })).toContainText('Estado de cuenta');
    expect(await anchoDelContenido()).toBe(1600);
    await page.goto('/dashboard');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Resumen de conciliación');
    expect(await anchoDelContenido()).toBe(1240);

    for (const ancho of [1366, 400]) {
      await page.setViewportSize({ width: ancho, height: 900 });
      await page.goto('/cortes/7/estado-cuenta');
      await expect(page.getByRole('heading', { level: 1 })).toContainText('Estado de cuenta');
      expect(await desbordaALoAncho()).toBe(false);
    }
  });
});
