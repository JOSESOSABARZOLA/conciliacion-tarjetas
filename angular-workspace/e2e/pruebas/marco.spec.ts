import { expect, test } from '@playwright/test';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Marco del panel (rediseño, plan §5)', () => {
  test('CP-RNF070-6 en pantalla ancha el menú lateral está a la vista, con el logotipo y el usuario con su rol', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');

    const menu = page.getByRole('navigation', { name: 'Principal' });
    await expect(menu.getByRole('link', { name: 'Tablero' })).toHaveAttribute('aria-current', 'page');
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
});
