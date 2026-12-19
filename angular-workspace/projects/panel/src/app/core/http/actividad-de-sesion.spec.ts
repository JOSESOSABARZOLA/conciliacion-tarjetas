import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { AvisoDeSesion } from '../sesion/aviso-de-sesion';
import { actividadDeSesion } from './actividad-de-sesion';

function preparar() {
  const registrarActividad = vi.fn();
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(withInterceptors([actividadDeSesion])),
      provideHttpClientTesting(),
      { provide: AvisoDeSesion, useValue: { registrarActividad } },
    ],
  });
  return { http: TestBed.inject(HttpClient), control: TestBed.inject(HttpTestingController), registrarActividad };
}

describe('actividadDeSesion (UXC-32)', () => {
  it('cada respuesta de la API cuenta como actividad, también un error que llegó al servidor', async () => {
    const { http, control, registrarActividad } = preparar();
    const bien = firstValueFrom(http.get('/api/v1/cortes/7'));
    control.expectOne('/api/v1/cortes/7').flush({});
    await bien;
    expect(registrarActividad).toHaveBeenCalledTimes(1);

    const mal = firstValueFrom(http.get('/api/v1/cortes/8')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/8').flush(null, { status: 404, statusText: 'No existe' });
    await mal;
    expect(registrarActividad).toHaveBeenCalledTimes(2);
  });

  it('no cuentan un 401, un fallo de red ni lo que no es de la API', async () => {
    const { http, control, registrarActividad } = preparar();
    const sinSesion = firstValueFrom(http.get('/api/v1/cortes/7')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 401, statusText: 'Sin sesión' });
    await sinSesion;

    const sinRed = firstValueFrom(http.get('/api/v1/cortes/8')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/8').error(new ProgressEvent('error'));
    await sinRed;

    const otro = firstValueFrom(http.get('/assets/algo.json'));
    control.expectOne('/assets/algo.json').flush({});
    await otro;

    expect(registrarActividad).not.toHaveBeenCalled();
  });
});
