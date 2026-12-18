import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Sesion } from '../sesion/sesion';
import { sesionVencida } from './sesion-vencida';

function preparar(urlActual: string): { http: HttpClient; control: HttpTestingController; navegar: ReturnType<typeof vi.fn>; olvidar: ReturnType<typeof vi.fn> } {
  const olvidar = vi.fn();
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([sesionVencida])),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { olvidar } },
    ],
  });
  const router = TestBed.inject(Router);
  vi.spyOn(router, 'url', 'get').mockReturnValue(urlActual);
  const navegar = vi.fn().mockResolvedValue(true);
  router.navigate = navegar;
  return { http: TestBed.inject(HttpClient), control: TestBed.inject(HttpTestingController), navegar, olvidar };
}

describe('sesionVencida (NAV-5; UXA-05)', () => {
  it('CP-RNF070-76 ante un 401, olvida la sesión y lleva al acceso con el aviso y la pantalla en que se estaba', async () => {
    const { http, control, navegar, olvidar } = preparar('/errores/7?rastro=3');
    const respuesta = firstValueFrom(http.get('/api/v1/cortes/7')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 401, statusText: 'Sin sesión' });
    await respuesta;

    expect(olvidar).toHaveBeenCalled();
    expect(navegar).toHaveBeenCalledWith(['/acceso'], {
      queryParams: { motivo: 'sesion-vencida', returnUrl: '/errores/7?rastro=3' },
    });
  });

  it('CP-RNF070-76 desde una dirección que no es interna, lleva al acceso sin vuelta', async () => {
    const { http, control, navegar } = preparar('/acceso');
    const respuesta = firstValueFrom(http.get('/api/v1/cortes/7')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 401, statusText: 'Sin sesión' });
    await respuesta;

    expect(navegar).toHaveBeenCalledWith(['/acceso'], { queryParams: { motivo: 'sesion-vencida' } });
  });

  it('un 401 de la propia sesión (/me, /auth/) no navega: lo resuelve quien la pidió', async () => {
    const { http, control, navegar } = preparar('/dashboard');
    const respuesta = firstValueFrom(http.get('/api/v1/me')).catch((error: unknown) => error);
    control.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Sin sesión' });
    await respuesta;

    expect(navegar).not.toHaveBeenCalled();
  });
});
