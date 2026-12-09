import { test } from '@playwright/test';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { ApiSintetica, conApiSintetica } from '../soporte/api-sintetica';

/**
 * Capturas de referencia de cada pantalla con los datos sintéticos, a 1440 y a 400 px, para revisar el rediseño a ojo
 * (plan §9). No comprueban nada: solo corren con `CAPTURAS=<carpeta>`, que es donde se guardan, fuera del repositorio.
 */
const CARPETA = process.env['CAPTURAS'];

const PANTALLAS: { nombre: string; ruta: string; api: () => ApiSintetica }[] = [
  { nombre: 'tablero', ruta: '/dashboard', api: () => apiDelTablero() },
];

test.describe('Capturas de referencia', () => {
  test.skip(!CARPETA, 'Solo con CAPTURAS=<carpeta>');

  for (const pantalla of PANTALLAS) {
    for (const ancho of [1440, 400]) {
      test(`${pantalla.nombre} a ${ancho} px`, async ({ page }) => {
        await page.setViewportSize({ width: ancho, height: 900 });
        await conApiSintetica(page, pantalla.api());
        await page.goto(pantalla.ruta);
        await page.waitForLoadState('networkidle');
        await page.screenshot({ path: `${CARPETA}/${pantalla.nombre}-${ancho}.png`, fullPage: true });
      });
    }
  }
});
