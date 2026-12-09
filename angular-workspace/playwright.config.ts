import { defineConfig, devices } from '@playwright/test';

/**
 * Pruebas de punta a punta del panel (D9, AP-310): la cifra que muestra el panel es la del backend
 * (angular-workspace/CLAUDE.md, criterios de aprobación). El panel corre con `ng serve` en su propio puerto y con un
 * proxy que no lleva a ningún backend (e2e/proxy.e2e.json): cada prueba responde la API con datos sintéticos
 * (e2e/soporte/api-sintetica.ts), así que nunca toca una base con datos reales.
 *
 * Navegador: el Chromium de Playwright (`npx playwright install chromium`) o uno del sistema con
 * `PLAYWRIGHT_CHROMIUM=/ruta/al/chromium`.
 */
const PUERTO = 4310;

export default defineConfig({
  testDir: './e2e/pruebas',
  fullyParallel: true,
  forbidOnly: !!process.env['CI'],
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: `http://localhost:${PUERTO}`,
    locale: 'es-EC',
    timezoneId: 'America/Guayaquil',
    trace: 'retain-on-failure',
    launchOptions: { executablePath: process.env['PLAYWRIGHT_CHROMIUM'] || undefined },
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } } }],
  webServer: {
    command: `npx ng serve panel --port ${PUERTO} --proxy-config e2e/proxy.e2e.json`,
    url: `http://localhost:${PUERTO}`,
    reuseExistingServer: !process.env['CI'],
    timeout: 180_000,
  },
});
