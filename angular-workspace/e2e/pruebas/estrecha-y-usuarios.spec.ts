import { expect, test } from '@playwright/test';
import { apiDelCorte7, apiDelCorte7EnLaEtapa } from '../datos/corte-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { apiDeLosUsuarios, USUARIOS } from '../datos/usuarios-de-ejemplo';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { apiDeLosSobrantes } from '../datos/sobrantes-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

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

test.describe('Lo que se pulsa mide 24 × 24 px como mínimo a 390 px (A2 del cierre; WCAG 2.5.8)', () => {
  for (const pantalla of PANTALLAS) {
    test(`CP-RNF070-328 ${pantalla.nombre}`, async ({ page }) => {
      await page.setViewportSize({ width: 390, height: 844 });
      await conApiSintetica(page, pantalla.api());
      await page.goto(pantalla.ruta);
      await expect(page.locator('h1').first()).toBeVisible();
      await expect(page.locator('conc-cargando')).toHaveCount(0);
      const pequenos = await page.evaluate(() =>
        Array.from(document.querySelectorAll<HTMLElement>('main a, main button, main summary'))
          .filter((uno) => {
            const { width, height } = uno.getBoundingClientRect();
            // El enlace dentro de una frase es la excepción del criterio
            const enFrase =
              uno.tagName === 'A' &&
              Array.from(uno.parentElement!.childNodes).some((nodo) => nodo.nodeType === Node.TEXT_NODE && /\p{L}{2}/u.test(nodo.textContent ?? ''));
            return uno.checkVisibility() && width > 1 && !enFrase && (width < 23.5 || height < 23.5);
          })
          .map((uno) => `${uno.tagName}.${uno.className} «${uno.textContent?.trim().slice(0, 40)}» ${JSON.stringify(uno.getBoundingClientRect())}`),
      );
      expect(pequenos).toEqual([]);
    });
  }
});

test.describe('Corte cerrado: solo consulta (F46 del cierre)', () => {
  for (const [ruta, api] of [
    ['sobrantes', apiDeLosSobrantes],
    ['errores', apiDeLosErrores7],
  ] as const) {
    test(`CP-RNF070-329 en ${ruta} no quedan casillas ni acciones, con el corte que da el servidor`, async ({ page }) => {
      await conApiSintetica(page, { ...api(), 'GET /cortes/7': apiDelCorte7EnLaEtapa('cerrado')['GET /cortes/7'] });
      await page.goto(`/cortes/7/${ruta}`);
      await expect(page.getByText('Corte cerrado: solo consulta.')).toBeVisible();
      await expect(page.locator('tbody tr').first()).toBeVisible();
      await expect(page.getByRole('checkbox')).toHaveCount(0);
      await expect(page.getByRole('button', { name: /Devolver a errores|Reprocesar|Derivar|Descartar/ })).toHaveCount(0);
    });
  }
});
