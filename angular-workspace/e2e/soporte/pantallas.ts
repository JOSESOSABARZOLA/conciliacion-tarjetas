import { Page } from '@playwright/test';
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
import { apiDeLosUsuarios } from '../datos/usuarios-de-ejemplo';
import { apiDelVoucher501 } from '../datos/voucher-de-ejemplo';
import { apiDelTablero } from '../datos/semana-de-ejemplo';
import { ApiSintetica } from './api-sintetica';

/**
 * Cada pantalla del panel con sus datos sintéticos: la recorren las capturas de referencia y las comprobaciones finales
 * del rediseño (UX-05, incremento 7).
 */
/** `antes`: lo que se hace en la pantalla antes de la captura, como abrir el panel lateral. */
export const PANTALLAS: { nombre: string; ruta: string; api: () => ApiSintetica; antes?: (page: Page) => Promise<void> }[] = [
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
    antes: (page) => page.getByRole('button', { name: 'Ver detalle de liquidacion-liq-a-sintetica.xlsx' }).click(),
  },
  {
    nombre: 'cortes',
    ruta: '/cortes',
    api: () => apiDeLosCortes(),
    antes: async (page) => {
      await page.getByRole('button', { name: /acciones del corte del 12 al 16-nov-2026/ }).click();
      // Un menú desde 720 px; por debajo, la hoja inferior de acciones (M-06)
      await page
        .getByRole('menuitem', { name: 'Ver resultado' })
        .or(page.getByRole('dialog', { name: /^Más acciones de/ }).getByRole('button', { name: 'Ver resultado' }))
        .click();
      // La hoja ejecuta la acción al cerrarse: se espera al resultado antes de la captura
      await page.getByRole('region', { name: 'Corrida 15' }).waitFor();
    },
  },
  {
    nombre: 'sobrantes',
    ruta: '/cortes/7/sobrantes',
    api: () => apiDeLosSobrantes(),
    antes: (page) => page.getByRole('checkbox', { name: 'Elegir el sobrante 61' }).check(),
  },
  {
    nombre: 'exportacion',
    ruta: '/cortes/7/erp',
    api: () => apiDeLaExportacion7(),
    antes: async (page) => {
      await page.locator('.comprobante').first().waitFor();
      // Por debajo de 1024 px no se genera (UXS-12): la ventana solo se abre en el escritorio
      const generar = page.getByRole('button', { name: 'Generar un archivo nuevo' });
      if ((await generar.count()) > 0) {
        await generar.click();
        await page.getByRole('textbox', { name: /Fecha contable/ }).fill('30/11/2026');
        await page.getByRole('checkbox', { name: 'Exportar solo lo conciliado' }).check();
        await page.getByRole('region', { name: 'Control contable' }).waitFor();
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
    antes: (page) => page.getByRole('button', { name: 'Ver detalle del evento 31' }).click(),
  },
  { nombre: 'usuarios', ruta: '/usuarios', api: () => apiDeLosUsuarios() },
  { nombre: 'acceso', ruta: '/acceso', api: () => ({ 'GET /me': { estado: 401, cuerpo: { title: 'Sin sesión' } } }) },
];
