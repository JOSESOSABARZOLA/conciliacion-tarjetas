import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Progreso } from '../api/contrato';
import { ProgresoService, SONDEO_VISIBLE_MS } from './progreso';

const avance = (estado: string, porcentaje: number): Progreso =>
  ({ corridaId: 15, estado, paso: 'CRUZAR', pasoEtiqueta: 'Cruzando', procesados: porcentaje, total: 100, porcentaje, etaSegundos: null, iniciadaAt: '', actualizadoAt: '', error: null }) as Progreso;

describe('ProgresoService (AP-057 §6.3; UXT-08)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
  });
  afterEach(() => vi.useRealTimers());

  it('CP-RNF070-80 consulta el avance cada 2 s mientras la corrida se ejecuta y se detiene al terminar', async () => {
    const servicio = TestBed.inject(ProgresoService);
    const control = TestBed.inject(HttpTestingController);
    const seguimiento = servicio.seguir(15);

    control.expectOne('/api/v1/corridas/15/progreso').flush(avance('EN_EJECUCION', 40));
    await vi.advanceTimersByTimeAsync(0);
    expect(seguimiento.avance()?.porcentaje).toBe(40);
    expect(seguimiento.final()).toBeNull();

    await vi.advanceTimersByTimeAsync(SONDEO_VISIBLE_MS);
    control.expectOne('/api/v1/corridas/15/progreso').flush(avance('COMPLETADA', 100));
    await vi.advanceTimersByTimeAsync(0);
    expect(seguimiento.final()?.estado).toBe('COMPLETADA');

    await vi.advanceTimersByTimeAsync(SONDEO_VISIBLE_MS * 3);
    control.verify();
  });

  it('CP-RNF070-80 salir y volver retoma el mismo seguimiento, sin una consulta más', async () => {
    const servicio = TestBed.inject(ProgresoService);
    const control = TestBed.inject(HttpTestingController);
    const primero = servicio.seguir(15);
    control.expectOne('/api/v1/corridas/15/progreso').flush(avance('EN_EJECUCION', 10));
    await vi.advanceTimersByTimeAsync(0);

    expect(servicio.seguir(15)).toBe(primero);
    control.expectNone('/api/v1/corridas/15/progreso');
    servicio.detener(15);
  });

  it('CP-RNF070-80 sin conexión lo dice y sigue consultando: no supone que la corrida murió', async () => {
    const servicio = TestBed.inject(ProgresoService);
    const control = TestBed.inject(HttpTestingController);
    const seguimiento = servicio.seguir(15);

    control.expectOne('/api/v1/corridas/15/progreso').error(new ProgressEvent('error'));
    await vi.advanceTimersByTimeAsync(0);
    expect(seguimiento.sinConexion()).toBe(true);

    await vi.advanceTimersByTimeAsync(SONDEO_VISIBLE_MS);
    control.expectOne('/api/v1/corridas/15/progreso').flush(avance('EN_EJECUCION', 50));
    await vi.advanceTimersByTimeAsync(0);
    expect(seguimiento.sinConexion()).toBe(false);
    servicio.detener(15);
  });
});
