import { expect, test } from '@playwright/test';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { conApiSintetica } from '../soporte/api-sintetica';

test.describe('Reportes, histórico y reglas (rediseño, plan §7)', () => {
  test('CP-RNF075-12 exportables e histórico muestran lo que llega del backend, sin contar nada', async ({ page }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/cortes/7/exportables');
    const exportables = page.getByRole('region', { name: 'Descargas archivadas del liquidador' }).locator('tbody tr');
    await expect(exportables).toHaveCount(2);
    await expect(exportables.first()).toContainText('19');

    // El histórico busca al pulsar «Buscar» o al volver con una búsqueda en la dirección (UXS-14)
    await page.goto('/historico');
    await expect(page.getByText('Elija los filtros y busque')).toBeVisible();
    await page.getByRole('button', { name: 'Buscar', exact: true }).click();
    await expect(page).toHaveURL(/buscado=si/);
    const historico = page.locator('tbody tr');
    await expect(historico).toHaveCount(4);
    await expect(historico.first()).toContainText('Reproceso de errores: 19 vales, cuadra');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-296 un reporte que espera dice qué falta y lleva a resolverlo; el que falla explica el motivo del servidor en su fila (N15 y N16)', async ({
    page,
  }) => {
    const motivo = { status: 503, codigo: 'SERVICIO_NO_DISPONIBLE', quePaso: 'El almacén de archivos no responde.' };
    const { sinRespuesta } = await conApiSintetica(page, {
      ...apiDeLasConsultas(),
      'GET /cortes/7/libro-de-cuadre.xlsx': { estado: 503, cuerpo: motivo },
    });
    await page.goto('/cortes/7/exportables');
    await expect(page.getByRole('heading', { level: 1, name: 'Reportes' })).toBeVisible();
    const libro = page.getByRole('listitem').filter({ hasText: 'Libro de cuadre' });
    const descargar = libro.getByRole('button', { name: 'Descargar Libro de cuadre' });
    await descargar.click();
    await expect(libro).toContainText('El almacén de archivos no responde.');
    await expect(page.locator('conc-diagnostico')).toHaveCount(1);
    await expect(descargar).toBeFocused();

    await page.unroute('**/api/v1/**');
    await page.route('**/api/v1/cortes/7/libro-de-cuadre.xlsx', async (ruta) => {
      await new Promise((listo) => setTimeout(listo, 400));
      await ruta.fulfill({ status: 200, headers: { 'Content-Disposition': 'attachment; filename="libro-de-cuadre.xlsx"' }, body: 'bytes' });
    });
    const bajada = page.waitForEvent('download');
    await libro.getByRole('button', { name: 'Volver a intentar' }).click();
    const preparando = libro.getByRole('button', { name: 'Preparando… Libro de cuadre' });
    await expect(preparando).toBeFocused();
    expect((await bajada).suggestedFilename()).toBe('libro-de-cuadre.xlsx');
    await expect(page.getByText('Descarga lista: Libro de cuadre.')).toBeVisible();
    await expect(descargar).toBeFocused();

    await conApiSintetica(page, apiDeLosCruces7());
    const asiento = page.getByRole('listitem').filter({ hasText: 'Asiento de cobro' });
    await expect(asiento.getByRole('button')).toHaveAccessibleDescription('Falta decidir 2 cruces.');
    await asiento.getByRole('link', { name: 'Revisar los cruces' }).click();
    await expect(page).toHaveURL(/\/cortes\/7\/cruces/);
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-24 en las reglas, el liquidador se elige con botones y las diferencias se leen en una tabla', async ({
    page,
  }) => {
    const { sinRespuesta } = await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/bank-packs/1');

    const liquidadores = page.getByRole('group', { name: 'Liquidador' });
    await expect(liquidadores.getByRole('button', { name: 'Liquidador A' })).toHaveAttribute('aria-pressed', 'true');
    await expect(liquidadores.getByRole('button', { name: 'Pack común' })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Versión 0.20.0 · vigente' })).toBeVisible();

    await page.getByRole('button', { name: 'Ver diferencias' }).click();
    const diferencias = page.getByRole('region', { name: /Diferencias de 0.19.0 a 0.20.0/ });
    await expect(diferencias.locator('tbody tr')).toHaveCount(1);
    await expect(diferencias).toContainText('matching.yaml');
    expect(sinRespuesta).toEqual([]);
  });

  test('CP-RNF070-139 la comparación de reglas sobrevive a recargar, con el cambio en palabras (UXS-16)', async ({ page }) => {
    await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/bank-packs/1');
    await page.getByRole('button', { name: 'Ver diferencias' }).click();
    await expect(page).toHaveURL(/contra=9/);

    await page.reload();
    const diferencias = page.getByRole('region', { name: /Diferencias de 0.19.0 a 0.20.0/ });
    await expect(diferencias).toContainText('Cambiado');
    await expect(diferencias).not.toContainText('CAMBIADO');
  });

  test('CP-RNF070-143 «Atrás» devuelve el histórico a la búsqueda anterior (UXV-12)', async ({ page }) => {
    await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/historico');
    const campo = page.getByLabel('Buscar', { exact: true });
    for (const texto of ['uno', 'dos']) {
      await campo.fill(texto);
      await page.getByRole('button', { name: 'Buscar', exact: true }).click();
      await expect(page).toHaveURL(new RegExp(`texto=${texto}`));
    }

    await page.goBack();
    await expect(page).toHaveURL(/texto=uno/);
    await expect(campo).toHaveValue('uno');
    await page.goForward();
    await expect(campo).toHaveValue('dos');
  });

  test('CP-RNF070-25 a 400 px exportables, histórico y reglas no se desplazan a lo ancho', async ({ page }) => {
    await page.setViewportSize({ width: 400, height: 800 });
    await conApiSintetica(page, apiDeLasConsultas());
    for (const ruta of ['/cortes/7/exportables', '/historico?buscado=si', '/bank-packs/1']) {
      await page.goto(ruta);
      await expect(page.locator('tbody tr').first()).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth), ruta).toBeLessThanOrEqual(400);
    }
  });

  test('CP-RNF070-135 los filtros del histórico sobreviven a recargar la página (UXD-24)', async ({ page }) => {
    await conApiSintetica(page, apiDeLasConsultas());
    await page.goto('/historico');
    await page.getByLabel('Buscar', { exact: true }).fill('reproceso');
    await page.getByRole('button', { name: 'Buscar', exact: true }).click();
    await expect(page).toHaveURL(/texto=reproceso/);

    await page.reload();
    await expect(page.getByLabel('Buscar', { exact: true })).toHaveValue('reproceso');
    await expect(page.locator('tbody tr').first()).toBeVisible();
    await expect(page.getByRole('status').filter({ hasText: 'resultados' })).toBeVisible();
  });
});

