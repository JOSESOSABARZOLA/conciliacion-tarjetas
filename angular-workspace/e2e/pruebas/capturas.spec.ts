import { Page, test } from '@playwright/test';
import { apiDeLosArchivos } from '../datos/archivos-de-ejemplo';
import { apiDeLaAuditoria } from '../datos/auditoria-de-ejemplo';
import { apiDeLasConsultas } from '../datos/consultas-de-ejemplo';
import { apiDeLosCortes } from '../datos/cortes-de-ejemplo';
import { apiDeLaExportacion7 } from '../datos/exportacion-de-ejemplo';
import { apiDeLosSobrantes } from '../datos/sobrantes-de-ejemplo';
import { apiDelCorte7, apiDelCorte7EnLaEtapa } from '../datos/corte-de-ejemplo';
import { apiDeLosCruces7 } from '../datos/cruces-de-ejemplo';
import { apiDeLosErrores7 } from '../datos/errores-de-ejemplo';
import { apiDelEstadoDeCuenta7 } from '../datos/estado-de-cuenta-de-ejemplo';
import { apiDelVoucher501 } from '../datos/voucher-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { ApiSintetica, conApiSintetica } from '../soporte/api-sintetica';

/**
 * Capturas de referencia de cada pantalla con los datos sintéticos, a 1440 y a 400 px, para revisar el rediseño a ojo
 * (plan §9). No comprueban nada: solo corren con `CAPTURAS=<carpeta>`, que es donde se guardan, fuera del repositorio.
 * Otros anchos, con `CAPTURAS_ANCHOS=1366,1920,400` (iteración 2: 1366 y 400 px, y 1920 para el ancho de datos).
 */
const CARPETA = process.env['CAPTURAS'];
const ANCHOS = (process.env['CAPTURAS_ANCHOS'] ?? '1440,400').split(',').map(Number);

/** `antes`: lo que se hace en la pantalla antes de la captura, como abrir el panel lateral. */
const PANTALLAS: { nombre: string; ruta: string; api: () => ApiSintetica; antes?: (page: Page) => Promise<void> }[] = [
  { nombre: 'tablero', ruta: '/dashboard', api: () => apiDelTablero() },
  { nombre: 'corte', ruta: '/cortes/7', api: () => apiDelCorte7() },
  { nombre: 'vales', ruta: '/cortes/7/vales', api: () => apiDelCorte7() },
  // El corte en cada etapa (AP-325): la 4 es la de `corte`
  { nombre: 'corte-etapa-1', ruta: '/cortes/7', api: () => apiDelCorte7EnLaEtapa(1) },
  { nombre: 'corte-etapa-2', ruta: '/cortes/7', api: () => apiDelCorte7EnLaEtapa(2) },
  { nombre: 'corte-etapa-3', ruta: '/cortes/7', api: () => apiDelCorte7EnLaEtapa(3) },
  { nombre: 'corte-cerrado', ruta: '/cortes/7', api: () => apiDelCorte7EnLaEtapa('cerrado') },
  { nombre: 'estado-de-cuenta', ruta: '/cortes/7/estado-cuenta', api: () => apiDelEstadoDeCuenta7() },
  { nombre: 'errores', ruta: '/cortes/7/errores?rastro=1', api: () => apiDeLosErrores7() },
  { nombre: 'cruces', ruta: '/cortes/7/cruces', api: () => apiDeLosCruces7() },
  { nombre: 'voucher', ruta: '/cortes/7/vales/501', api: () => apiDelVoucher501() },
  { nombre: 'carga', ruta: '/carga', api: () => apiDeLosArchivos() },
  {
    nombre: 'archivos',
    ruta: '/ingesta',
    api: () => apiDeLosArchivos(),
    antes: (page) => page.getByRole('button', { name: 'Ver el detalle de liquidacion-liq-a-sintetica.xlsx' }).click(),
  },
  {
    nombre: 'cortes',
    ruta: '/cortes',
    api: () => apiDeLosCortes(),
    antes: async (page) => {
      await page.getByRole('button', { name: /Acciones de el corte del 17-nov-2026/ }).click();
      await page.getByRole('menuitem', { name: 'Ver resultado' }).click();
    },
  },
  {
    nombre: 'sobrantes',
    ruta: '/sobrantes?corteId=7',
    api: () => apiDeLosSobrantes(),
    antes: (page) => page.getByRole('checkbox', { name: 'Elegir el sobrante 61' }).check(),
  },
  {
    nombre: 'exportacion',
    ruta: '/cortes/7/erp',
    api: () => apiDeLaExportacion7(),
    antes: async (page) => {
      // Por debajo de 1024 px no se genera (UXS-12): solo hay vista previa en el escritorio
      await page.getByRole('region', { name: 'Antes de generar' }).locator('li').first().waitFor();
      if ((await page.getByLabel('Fecha contable').count()) > 0) {
        await page.getByLabel('Fecha contable').fill('30/11/2026');
        await page.getByRole('button', { name: 'Ver la vista previa' }).click();
      }
    },
  },
  { nombre: 'exportables', ruta: '/cortes/7/exportables', api: () => apiDeLasConsultas() },
  { nombre: 'historico', ruta: '/historico?buscado=si', api: () => apiDeLasConsultas() },
  {
    nombre: 'reglas',
    ruta: '/bank-packs/1?contra=9',
    api: () => apiDeLasConsultas(),
    antes: (page) => page.getByRole('button', { name: 'Ver diferencias' }).click(),
  },
  {
    nombre: 'auditoria',
    ruta: '/auditoria',
    api: () => apiDeLaAuditoria(),
    antes: (page) => page.getByRole('button', { name: 'Ver el detalle del evento 31' }).click(),
  },
  { nombre: 'acceso', ruta: '/acceso', api: () => ({ 'GET /me': { estado: 401, cuerpo: { title: 'Sin sesión' } } }) },
];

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
