import { expect, test } from '@playwright/test';
import { apiDeLosCortes } from '../datos/cortes-de-ejemplo';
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
    await expect(page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Cortes', exact: true })).toBeVisible();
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

  test('CP-RNF070-54 un enlace de antes con la pantalla pedida (`/corridas?para=`) lleva a «Cortes», que dice qué falta, y el corte elegido abre esa pestaña', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, { ...apiDelEstadoDeCuenta7(), ...apiDeLosCortes() });
    await page.goto('/corridas?para=estado-cuenta');
    await expect(page).toHaveURL(/\/cortes\?para=estado-cuenta$/);
    const aviso = page.locator('[role="status"] .nota');
    await expect(aviso).toHaveText('Para ver el estado de cuenta, elija primero un corte: pulse su periodo en la tabla.');

    await page.getByRole('link', { name: /al 16-nov-2026 ?: ver el estado de cuenta$/ }).click();
    await expect(page).toHaveURL(/\/cortes\/7\/estado-cuenta$/);
    await expect(page.getByRole('region', { name: 'Control del corte' })).toBeVisible();
    // El corte queda recordado: el menú lleva a él, y sus pantallas son pestañas (NAV-1, NAV-3)
    const menu = page.getByRole('navigation', { name: 'Principal' });
    await expect(menu.getByRole('link', { name: /Corte reciente/ })).toHaveAttribute('href', '/cortes/7');
    await expect(menu.getByRole('link', { name: 'Errores', exact: true })).toHaveCount(0);
    await expect(
      page.getByRole('navigation', { name: 'Pantallas del corte' }).getByRole('link', { name: /^Estado de cuenta/ }),
    ).toHaveAttribute('aria-current', 'page');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-196 el elemento activo del menú lleva un marcador de forma, no solo el tono, y las migas separan con «›» (UXM-12; F3-2)', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, { ...apiDelEstadoDeCuenta7(), ...apiDeLosCortes() });
    await page.goto('/cortes/7/estado-cuenta');
    const activo = page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: /Corte reciente/ });
    await expect(activo).toHaveAttribute('aria-current', 'page');
    // El filete de 3 px en Azul VERIS a la izquierda
    expect(await activo.evaluate((enlace) => getComputedStyle(enlace).boxShadow)).toBe('rgb(39, 108, 240) 3px 0px 0px 0px inset');
    const otro = page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Cortes', exact: true });
    expect(await otro.evaluate((enlace) => getComputedStyle(enlace).boxShadow)).toBe('none');

    const segunda = page.getByRole('navigation', { name: 'Migas de pan' }).locator('li').nth(1);
    expect(await segunda.evaluate((miga) => getComputedStyle(miga, '::before').content)).toBe('"›" / ""');
    expect(sinRespuesta).toEqual([]);
  });
});
