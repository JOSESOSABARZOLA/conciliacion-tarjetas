import { expect, test } from '@playwright/test';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { ANALISTA, apiDelTablero } from '../datos/semana-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

/** Incremento 2a del rediseño (UX-05, AP-423): el marco accesible y la vuelta tras la sesión vencida. */
test.describe('Navegación accesible (rediseño, incremento 2a)', () => {
  test('CP-RNF070-84 «Saltar al contenido» es lo primero del teclado y lleva al contenido sin pasar por el menú (UXA-07)', async ({ page }) => {
    await conApiSintetica(page, apiDelTablero());
    await page.goto('/dashboard');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

    await page.keyboard.press('Tab');
    const saltar = page.getByRole('link', { name: 'Saltar al contenido' });
    await expect(saltar).toBeFocused();
    await expect(saltar).toBeInViewport();
    await page.keyboard.press('Enter');
    await expect(page.locator('main#contenido')).toBeFocused();
  });

  test('CP-RNF070-85 el título de la pestaña del navegador lleva la pantalla, el liquidador y el corte (NAV-6; UXA-04)', async ({ page }) => {
    await conApiSintetica(page, apiDelEstadoDeCuenta7());
    await page.goto('/cortes/7/estado-cuenta');

    await expect(page).toHaveTitle('Estado de cuenta · Liquidador A · corte del 12 al 16-nov-2026 · Conciliación de tarjetas');
  });

  test('CP-RNF070-86 al abrir otra pantalla desde el menú, el foco va a su título (UXK-13)', async ({ page }) => {
    await conApiSintetica(page, { ...apiDelTablero(), ...apiDeLasConsultas() });
    await page.goto('/dashboard');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

    await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Histórico' }).click();
    await expect(page.getByRole('heading', { level: 1 })).toBeFocused();
    await expect(page.getByRole('heading', { level: 1 })).toContainText('Histórico');
  });

  test('CP-RNF070-87 si la sesión vence, el acceso lo dice y al entrar vuelve a la misma pantalla (NAV-5; UXA-05)', async ({ page }) => {
    await conApiSintetica(page, { ...apiDeLasConsultas(), 'GET /historico': { estado: 401, cuerpo: { title: 'Sin sesión' } } });
    // Con una búsqueda en la dirección, el histórico consulta al abrir (UXS-14)
    await page.goto('/historico?buscado=si');

    await expect(page).toHaveURL(/\/acceso\?/);
    expect(new URL(page.url()).searchParams.get('returnUrl')).toBe('/historico?buscado=si');
    await expect(page.getByRole('status')).toContainText('Su sesión venció');

    // Ya con sesión, el histórico responde
    await conApiSintetica(page, { ...apiDeLasConsultas(), 'POST /auth/login': ANALISTA });
    await page.getByLabel('Correo').fill('ana@sintetico.invalid');
    await page.getByRole('button', { name: 'Entrar' }).click();
    await expect(page).toHaveURL(/\/historico\?buscado=si$/);
  });

  test('CP-RNF070-88 una consulta que falla un momento se repite sola; una acción no se repite nunca (UXD-24)', async ({ page }) => {
    let consultas = 0;
    let entradas = 0;
    page.on('request', (peticion) => {
      const camino = new URL(peticion.url()).pathname;
      if (camino === '/api/v1/historico') consultas++;
      if (camino === '/api/v1/auth/login') entradas++;
    });
    await conApiSintetica(page, apiDeLasConsultas());
    // La primera consulta del histórico falla con 503 y la siguiente responde
    let primera = true;
    await page.route('**/api/v1/historico**', async (ruta) => {
      if (primera) {
        primera = false;
        await ruta.fulfill({ status: 503, contentType: 'application/problem+json', body: '{"title":"No disponible"}' });
      } else {
        await ruta.fallback();
      }
    });
    await page.goto('/historico?buscado=si');
    await expect(page.locator('tbody tr').first()).toBeVisible();
    expect(consultas).toBe(2);

    await conApiSintetica(page, {
      'GET /me': { estado: 401, cuerpo: { title: 'Sin sesión' } },
      'POST /auth/login': { estado: 503, cuerpo: { title: 'No disponible' } },
    });
    await page.goto('/acceso');
    await page.getByLabel('Correo').fill('ana@sintetico.invalid');
    await page.getByRole('button', { name: 'Entrar' }).click();
    await expect(page.getByRole('alert')).toBeVisible();
    await page.waitForTimeout(4500);
    expect(entradas).toBe(1);
  });
});
