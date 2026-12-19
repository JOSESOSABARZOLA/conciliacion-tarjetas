import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { reintento } from './reintento';

function preparar(): { http: HttpClient; control: HttpTestingController } {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(withInterceptors([reintento])), provideHttpClientTesting()],
  });
  return { http: TestBed.inject(HttpClient), control: TestBed.inject(HttpTestingController) };
}

describe('reintento (UXD-24, DEC-027)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('CP-RNF070-77 una consulta que falla por un motivo pasajero se repite a 1 s y a 3 s, y sale bien', async () => {
    const { http, control } = preparar();
    const respuesta = firstValueFrom(http.get<{ ok: boolean }>('/api/v1/cortes/7'));

    control.expectOne('/api/v1/cortes/7').flush(null, { status: 503, statusText: 'No disponible' });
    await vi.advanceTimersByTimeAsync(999);
    control.expectNone('/api/v1/cortes/7');
    await vi.advanceTimersByTimeAsync(1);
    control.expectOne('/api/v1/cortes/7').error(new ProgressEvent('error'));
    await vi.advanceTimersByTimeAsync(3000);
    control.expectOne('/api/v1/cortes/7').flush({ ok: true });

    expect(await respuesta).toEqual({ ok: true });
  });

  it('CP-RNF070-77 después de dos reintentos, el error llega a la pantalla', async () => {
    const { http, control } = preparar();
    const respuesta = firstValueFrom(http.get('/api/v1/cortes/7')).catch((error: unknown) => error);

    control.expectOne('/api/v1/cortes/7').flush(null, { status: 502, statusText: 'Proxy' });
    await vi.advanceTimersByTimeAsync(1000);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 502, statusText: 'Proxy' });
    await vi.advanceTimersByTimeAsync(3000);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 502, statusText: 'Proxy' });

    expect(((await respuesta) as { status: number }).status).toBe(502);
    control.verify();
  });

  it('CP-RNF070-77 no repite un error del servidor que no es pasajero, ni ninguna acción (POST)', async () => {
    const { http, control } = preparar();
    const consulta = firstValueFrom(http.get('/api/v1/cortes/7')).catch((error: unknown) => error);
    control.expectOne('/api/v1/cortes/7').flush(null, { status: 500, statusText: 'Error' });
    expect(((await consulta) as { status: number }).status).toBe(500);

    const accion = firstValueFrom(http.post('/api/v1/sobrantes/derivar', { sobranteIds: [1] })).catch((error: unknown) => error);
    control.expectOne('/api/v1/sobrantes/derivar').flush(null, { status: 503, statusText: 'No disponible' });
    expect(((await accion) as { status: number }).status).toBe(503);
    await vi.advanceTimersByTimeAsync(5000);
    control.verify();
  });
});
