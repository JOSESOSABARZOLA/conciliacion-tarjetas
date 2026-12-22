import { provideHttpClient, withInterceptors, withXhr, withXsrfConfiguration } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, RouteReuseStrategy, TitleStrategy, withComponentInputBinding, withRouterConfig } from '@angular/router';
import { routes } from './app.routes';
import { actividadDeSesion } from './core/http/actividad-de-sesion';
import { reintento } from './core/http/reintento';
import { clavePorCambiar, sesionVencida } from './core/http/sesion-vencida';
import { TituloDeLaPagina } from './core/marco/titulo-de-la-pagina';
import { VolverAtras } from './core/marco/volver-atras';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // Las pestañas del corte reciben `corteId` de su ruta padre (`cortes/:corteId`, NAV-4)
    provideRouter(routes, withComponentInputBinding(), withRouterConfig({ paramsInheritanceStrategy: 'always' })),
    // El título de la pestaña del navegador con el liquidador y el corte (NAV-6)
    { provide: TitleStrategy, useExisting: TituloDeLaPagina },
    // «Atrás» y «Adelante» devuelven la pantalla a los filtros de la dirección (UXV-12)
    { provide: RouteReuseStrategy, useExisting: VolverAtras },
    // Token antifalsificación del backend (AP-192, opción A de PAP-06): cookie XSRF-TOKEN, cabecera X-XSRF-TOKEN
    provideHttpClient(
      // XHR y no Fetch, el de Angular por omisión: solo XHR informa el avance de una subida (AP-320)
      withXhr(),
      withXsrfConfiguration({ cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' }),
      // Primero el reintento de las consultas por fallos pasajeros (UXD-24); después, la sesión vencida (NAV-5); al final,
      // la actividad para el aviso de sesión (UXC-32), que así anota cada respuesta, también la de cada reintento
      // y la contraseña por cambiar (DEC-075)
      withInterceptors([reintento, sesionVencida, clavePorCambiar, actividadDeSesion]),
    ),
  ],
};
