import { expect, test } from '@playwright/test';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

/**
 * UXC-32 (UXQ-05; WCAG 2.2.1; AP-433): el aviso antes de que la sesión venza por inactividad. El reloj de la página es
 * el de Playwright, que se adelanta sin esperar los 30 minutos.
 */
test.describe('Aviso de sesión (UXC-32)', () => {
  test('CP-RNF070-150 avisa a los 28 minutos sin actividad, «Seguir trabajando» renueva y, si nadie responde, el acceso dice que venció', async ({ page }) => {
    await page.clock.install();
    let consultasDeLaSesion = 0;
    page.on('request', (peticion) => {
      if (new URL(peticion.url()).pathname === '/api/v1/me') consultasDeLaSesion++;
    });
    await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/historico');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    const alEntrar = consultasDeLaSesion;

    const aviso = page.getByRole('alertdialog', { name: 'Su sesión está por cerrarse' });
    await page.clock.fastForward('27:50');
    await expect(aviso).toHaveCount(0);

    await page.clock.fastForward('00:10');
    await expect(aviso).toBeVisible();
    await expect(aviso).toHaveAccessibleDescription(/Se cerrará en 2 minutos/);
    await expect(aviso.getByRole('button', { name: 'Seguir trabajando' })).toBeFocused();

    // Con el teclado: Intro sobre el botón enfocado sigue trabajando y consulta /me, que renueva la sesión
    await page.keyboard.press('Enter');
    await expect(aviso).toHaveCount(0);
    await expect.poll(() => consultasDeLaSesion).toBe(alEntrar + 1);

    // La cuenta empezó otra vez: a los 28 minutos de la renovación, el aviso vuelve; nadie responde y vence
    await page.clock.fastForward('28:00');
    await expect(aviso).toBeVisible();
    await page.clock.runFor(2 * 60_000);

    await expect(page).toHaveURL(/\/acceso\?/);
    expect(new URL(page.url()).searchParams.get('returnUrl')).toBe('/historico');
    await expect(page.getByRole('status')).toContainText('Su sesión venció');
    await expect(aviso).toHaveCount(0);
  });
});
