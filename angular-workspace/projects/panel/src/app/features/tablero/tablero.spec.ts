import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Banco, Tablero as TableroDeLaApi } from '../../core/api/contrato';
import { Tablero } from './tablero';

const DINERS: Banco = {
  id: 1,
  codigo: 'diners',
  nombre: 'Diners Club',
  esAdquirente: true,
  esReceptor: false,
  marcas: [],
};

const CON_UN_CORTE: TableroDeLaApi = {
  alertas: [],
  tarjetas: [
    {
      bancoId: 1,
      semaforo: 'AMARILLO',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-25',
      fechaHasta: '2026-12-01',
      corteId: 7,
      pctCruce: '73.68',
      errores: 5,
      debiles: 0,
      sobrantes: 0,
      numeroDiarioAx: null,
    },
  ],
  trabajoPendiente: [{ tipo: 'ERRORES', bancoId: 1, corteId: 7, cantidad: 5 }],
};

async function abrir(): Promise<{ elemento: HTMLElement; http: HttpTestingController; estable: () => Promise<void> }> {
  await TestBed.configureTestingModule({
    imports: [Tablero],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  const fixture = TestBed.createComponent(Tablero);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([DINERS]);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  await estable();
  return { elemento: fixture.nativeElement as HTMLElement, http, estable };
}

describe('Tablero', () => {
  it('CP-050-01-10 muestra la tarjeta del liquidador con las cifras del backend y su trabajo pendiente', async () => {
    const { elemento, http, estable } = await abrir();

    const consulta = http.expectOne((peticion) => peticion.url === '/api/v1/dashboard');
    expect(consulta.request.params.get('semana')).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    consulta.flush(CON_UN_CORTE);
    await estable();

    const tarjeta = elemento.querySelector('mat-card') as HTMLElement;
    expect(tarjeta.textContent).toContain('Diners Club');
    expect(tarjeta.textContent).toContain('Semáforo: Con pendientes');
    expect(tarjeta.textContent).toContain('73.68 %');
    expect(tarjeta.textContent).toContain('Sin registrar');
    const bandeja = elemento.querySelector('table a') as HTMLAnchorElement;
    expect(bandeja.textContent).toContain('Ir a la bandeja');
    expect(bandeja.getAttribute('href')).toBe('/errores/7');
  });

  it('CP-050-01-11 una semana sin cortes ofrece limpiar el filtro y entonces pide el corte más reciente', async () => {
    const { elemento, http, estable } = await abrir();
    http.expectOne((peticion) => peticion.url === '/api/v1/dashboard').flush({
      alertas: [],
      tarjetas: [],
      trabajoPendiente: [],
    });
    await estable();

    expect(elemento.textContent).toContain('Ningún resultado con estos filtros.');
    const limpiar = Array.from(elemento.querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Limpiar filtros'),
    ) as HTMLButtonElement;
    limpiar.click();

    const masReciente = http.expectOne((peticion) => peticion.url === '/api/v1/dashboard');
    expect(masReciente.request.params.has('semana')).toBe(false);
    masReciente.flush(CON_UN_CORTE);
    await estable();
    expect(elemento.querySelector('mat-card')?.textContent).toContain('Diners Club');
  });

  it('CP-050-01-12 si la consulta falla, avisa y ofrece reintentar', async () => {
    const { elemento, http, estable } = await abrir();
    http
      .expectOne((peticion) => peticion.url === '/api/v1/dashboard')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await estable();

    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('No se pudo actualizar el estado.');
  });
});
