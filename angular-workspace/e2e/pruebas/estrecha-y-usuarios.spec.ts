import { expect, test } from '@playwright/test';
import { apiDelCorte7, apiDelCorte7EnLaEtapa } from '../datos/corte-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { apiDeLosUsuarios, USUARIOS } from '../datos/usuarios-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Pantalla estrecha y usuarios (fase 7 de las mejoras del panel)', () => {
  test('CP-RNF070-303 a 390 px las etapas van en una línea que se despliega; desde 720 px, la franja de siempre (M11)', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await conApiSintetica(page, apiDelCorte7());
    await page.goto('/cortes/7');
    const etapas = page.getByRole('region', { name: 'Etapas del corte' });
    const linea = etapas.getByRole('button', { name: 'Etapa 4 de 4: Cerrar el corte' });
    await expect(linea).toHaveAttribute('aria-expanded', 'false');
    await expect(etapas.locator('conc-pasos li').first()).toBeHidden();
    // Lo pendiente empieza en la primera pantalla
    await expect(page.getByRole('heading', { name: 'Cerrar el corte' })).toBeInViewport();
    await linea.click();
    await expect(etapas.locator('conc-pasos li')).toHaveCount(4);
    await expect(etapas.locator('conc-pasos li').first()).toBeVisible();

    await page.setViewportSize({ width: 720, height: 900 });
    await expect(linea).toHaveCount(0);
    await expect(etapas.locator('conc-pasos li').first()).toBeVisible();
  });

  test('CP-RNF070-304 a 390 px, con el corte cerrado, la línea dice que todas las etapas están listas (M11)', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await conApiSintetica(page, apiDelCorte7EnLaEtapa('cerrado'));
    await page.goto('/cortes/7');
    await expect(page.getByRole('button', { name: 'Las 4 etapas están listas' })).toBeVisible();
  });

  test('CP-RNF070-305 a 390 y a 320 px la salud del cruce es una tarjeta por liquidador, sin cortar nada y sigue siendo tabla (M20)', async ({
    page,
  }) => {
    for (const ancho of [390, 320]) {
      await page.setViewportSize({ width: ancho, height: 844 });
      await conApiSintetica(page, apiDelTablero());
      await page.goto('/dashboard');
      const salud = page.getByRole('region', { name: 'Salud del cruce por liquidador' });
      const filas = salud.locator('tbody tr');
      await expect(filas).toHaveCount(5);
      await expect(salud.getByRole('table')).toBeVisible();
      await expect(salud.getByRole('columnheader', { name: 'Semáforo' })).toHaveCount(1);
      await expect(filas.first().getByRole('cell')).toHaveCount(7);
      const salidos = await salud.locator('tbody :is(th, td, conc-estado, a)').evaluateAll(
        (nodos) => nodos.filter((nodo) => nodo.getBoundingClientRect().right > nodo.closest('tr')!.getBoundingClientRect().right).length,
      );
      expect(salidos, `a ${ancho} px`).toBe(0);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(ancho);
      expect(await salud.locator('.caja-tabla').evaluate((caja) => caja.scrollWidth <= caja.clientWidth)).toBe(true);
    }
  });

  test('CP-RNF070-306 «Editar» queda alineado en todas las filas y desactivar pide confirmación (M19)', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, {
      ...apiDeLosUsuarios(),
      'PATCH /usuarios/2': { ...USUARIOS[1], activo: false },
    });
    await page.goto('/usuarios');
    const editar = page.getByRole('button', { name: /^Editar a / });
    await expect(editar).toHaveCount(3);
    const lugares = await editar.evaluateAll((botones) => botones.map((boton) => Math.round(boton.getBoundingClientRect().x)));
    expect(new Set(lugares).size).toBe(1);
    // El bloqueo se lee entero: no queda bajo la columna fija de acciones
    const bloqueo = await page.locator('.bloqueado').boundingBox();
    const acciones = await page.locator('tbody .acciones').first().boundingBox();
    expect(bloqueo!.x + bloqueo!.width).toBeLessThanOrEqual(acciones!.x);
    await expect(page.getByRole('button', { name: 'Desactivar a Alba Administradora' })).toHaveCount(0);

    await page.getByRole('button', { name: 'Desactivar a Ana Analista' }).click();
    const ventana = page.getByRole('dialog', { name: '¿Desactivar a Ana Analista?' });
    await expect(ventana).toContainText('Deja de poder entrar al panel. Sus registros y su auditoría se conservan.');
    const cambio = page.waitForRequest((peticion) => peticion.method() === 'PATCH');
    await ventana.getByRole('button', { name: 'Desactivar' }).click();
    expect((await cambio).postDataJSON()).toEqual({ activo: false });
    await expect(ventana).toHaveCount(0);
    await expect(page.getByText('Ana Analista ya no puede entrar al panel.')).toBeVisible();
    expect(sinRespuesta).toEqual([]);
  });
});
