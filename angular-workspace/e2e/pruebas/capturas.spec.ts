import { test } from '@playwright/test';
import { conApiSintetica } from '../soporte/api-sintetica';
import { PANTALLAS } from '../soporte/pantallas';

/**
 * Capturas de referencia de cada pantalla con los datos sintéticos, a 1440 y a 400 px, para revisar el rediseño a ojo
 * (plan §9). No comprueban nada: solo corren con `CAPTURAS=<carpeta>`, que es donde se guardan, fuera del repositorio.
 * Otros anchos, con `CAPTURAS_ANCHOS=1366,1920,400` (iteración 2: 1366 y 400 px, y 1920 para el ancho de datos).
 */
const CARPETA = process.env['CAPTURAS'];
const ANCHOS = (process.env['CAPTURAS_ANCHOS'] ?? '1440,400').split(',').map(Number);

test.describe('Capturas de referencia', () => {
  test.skip(!CARPETA, 'Solo con CAPTURAS=<carpeta>');

  for (const pantalla of PANTALLAS) {
    for (const ancho of ANCHOS) {
      test(`${pantalla.nombre} a ${ancho} px`, async ({ page }) => {
        await page.setViewportSize({ width: ancho, height: 900 });
        await conApiSintetica(page, pantalla.api());
        await page.goto(pantalla.ruta);
        await page.waitForLoadState('networkidle');
        if (pantalla.antes) {
          await pantalla.antes(page);
          await page.waitForLoadState('networkidle');
        }
        // El que se desplaza es el contenido del marco, no el documento: la ventana crece hasta su alto
        const alto = await page.evaluate(() => document.querySelector('mat-sidenav-content')?.scrollHeight ?? 900);
        await page.setViewportSize({ width: ancho, height: Math.max(alto, 900) });
        // Capturas repetibles, para comparar antes y después píxel a píxel (UX-05, E0): sin el cursor encima de un botón
        // ni animaciones a medias
        await page.mouse.move(0, 0);
        await page.screenshot({ path: `${CARPETA}/${pantalla.nombre}-${ancho}.png`, animations: 'disabled', caret: 'hide' });
      });
    }
  }
});
