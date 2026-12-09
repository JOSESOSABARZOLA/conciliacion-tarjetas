import { Page } from '@playwright/test';

/** Una respuesta de la API: el cuerpo JSON y, si no es 200, su estado. */
export interface Respuesta {
  estado?: number;
  cuerpo: unknown;
}

/** Las respuestas por «MÉTODO /ruta» sin `/api/v1` ni parámetros: `'GET /cortes/7'`. */
export type ApiSintetica = Record<string, unknown | Respuesta>;

function esRespuesta(valor: unknown): valor is Respuesta {
  return typeof valor === 'object' && valor !== null && 'cuerpo' in valor;
}

/**
 * Responde toda llamada a `/api/v1` con los datos sintéticos de la prueba. Lo que no está en `api` recibe un 404 y
 * queda anotado en `sinRespuesta`, para que la prueba compruebe que no faltó nada: ninguna llamada sale del navegador.
 */
export async function conApiSintetica(page: Page, api: ApiSintetica): Promise<{ sinRespuesta: string[] }> {
  const sinRespuesta: string[] = [];
  await page.route('**/api/v1/**', async (ruta) => {
    const peticion = ruta.request();
    const camino = new URL(peticion.url()).pathname.replace(/^\/api\/v1/, '');
    const clave = `${peticion.method()} ${camino}`;
    if (!(clave in api)) {
      sinRespuesta.push(clave);
      await ruta.fulfill({ status: 404, contentType: 'application/problem+json', body: '{"title":"Sin respuesta sintética"}' });
      return;
    }
    const valor = api[clave];
    const respuesta = esRespuesta(valor) ? valor : { cuerpo: valor };
    await ruta.fulfill({
      status: respuesta.estado ?? 200,
      contentType: 'application/json',
      body: JSON.stringify(respuesta.cuerpo),
    });
  });
  return { sinRespuesta };
}
