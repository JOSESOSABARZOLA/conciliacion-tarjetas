import { provideHttpClient, withInterceptors, withXhr, withXsrfConfiguration } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { sesionVencida } from './core/http/sesion-vencida';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // Token antifalsificación del backend (AP-192, opción A de PAP-06): cookie XSRF-TOKEN, cabecera X-XSRF-TOKEN
    provideHttpClient(
      // XHR y no Fetch, el de Angular por omisión: solo XHR informa el avance de una subida (AP-320)
      withXhr(),
      withXsrfConfiguration({ cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' }),
      withInterceptors([sesionVencida]),
    ),
  ],
};
