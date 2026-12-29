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
      causaSemaforo: 'CON_ERRORES',
      estadoCorte: 'ABIERTO',
      fechaDesde: '2026-11-25',
      fechaHasta: '2026-12-01',
      valesDesde: '2026-11-26',
      valesHasta: '2026-11-30',
      corteId: 7,
      pctCruce: '73.68',
      errores: 5,
      debiles: 0,
      sobrantes: 0,
      numeroDiarioAx: null,
      estadoCuenta: null,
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
  it('CP-050-01-15 la tarjeta dice cuántas liquidaciones están conciliadas con el banco, con el color que más urge, y lleva al estado de cuenta', async () => {
    const { elemento, http, estable } = await abrir();
    const tarjeta = CON_UN_CORTE.tarjetas[0];
    const conCuenta: TableroDeLaApi = {
      ...CON_UN_CORTE,
      tarjetas: [
        {
          ...tarjeta,
          estadoCuenta: { liquidaciones: 12, conciliadas: 9, semaforo: { verde: 9, amarillo: 2, rojo: 0, gris: 1 } },
        },
        {
          ...tarjeta,
          bancoId: 2,
          corteId: 8,
          estadoCuenta: { liquidaciones: 1, conciliadas: 0, semaforo: { verde: 0, amarillo: 0, rojo: 1, gris: 0 } },
        },
        { ...tarjeta, bancoId: 3, corteId: 9 },
      ],
    };
    http.expectOne((peticion) => peticion.url === '/api/v1/dashboard').flush(conCuenta);
    await estable();

    const lineas = Array.from(elemento.querySelectorAll('tbody .estado-de-cuenta')) as HTMLElement[];
    expect(lineas[0].textContent).toContain('9 de 12 liquidaciones conciliadas');
    expect(lineas[0].textContent).toContain('Decidir');
    expect(lineas[0].querySelector('a')?.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(lineas[1].textContent).toContain('0 de 1 liquidación conciliada');
    expect(lineas[1].textContent).toContain('Falta el pago');
    expect(lineas[2].textContent?.trim()).toBe('Sin estado de cuenta');
    expect(lineas[2].querySelector('a')).toBeNull();
  });

  it('CP-050-01-10 muestra la fila del liquidador con las cifras del backend, y su trabajo pendiente como tarea', async () => {
    const { elemento, http, estable } = await abrir();

    const consulta = http.expectOne((peticion) => peticion.url === '/api/v1/dashboard');
    expect(consulta.request.params.get('semana')).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    consulta.flush(CON_UN_CORTE);
    await estable();

    const tarjeta = elemento.querySelector('tbody tr') as HTMLElement;
    expect(tarjeta.textContent).toContain('Diners Club');
    expect(tarjeta.textContent).toContain('Con pendientes');
    expect(tarjeta.querySelector('.cifra-cruce')?.textContent).toBe('73,68 %');
    expect(tarjeta.textContent).toContain('Sin registrar');
    const bandeja = elemento.querySelector('conc-lista-de-tareas a') as HTMLAnchorElement;
    expect(bandeja.textContent).toContain('Ir a la bandeja');
    expect(bandeja.getAttribute('href')).toBe('/cortes/7/errores');
  });

  it('CP-050-01-11 una semana sin cortes lo dice y ofrece ver la más reciente, que pide el corte más reciente', async () => {
    const { elemento, http, estable } = await abrir();
    http.expectOne((peticion) => peticion.url === '/api/v1/dashboard').flush({
      alertas: [],
      tarjetas: [],
      trabajoPendiente: [],
    });
    await estable();

    expect(elemento.textContent).toContain('No hay cortes que incluyan el');
    expect(elemento.textContent).not.toContain('filtros');
    const verMasReciente = Array.from(elemento.querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Ver la semana más reciente'),
    ) as HTMLButtonElement;
    verMasReciente.click();

    const masReciente = http.expectOne((peticion) => peticion.url === '/api/v1/dashboard');
    expect(masReciente.request.params.has('semana')).toBe(false);
    masReciente.flush(CON_UN_CORTE);
    await estable();
    expect(elemento.querySelector('tbody tr')?.textContent).toContain('Diners Club');
  });

  it('CP-050-01-12 si la consulta falla, avisa y ofrece reintentar', async () => {
    const { elemento, http, estable } = await abrir();
    http
      .expectOne((peticion) => peticion.url === '/api/v1/dashboard')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await estable();

    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('No se pudo actualizar el estado.');
  });

  it('CP-RNF070-311 las liquidaciones por decidir y sin pago son tareas que llevan a su estado de cuenta, y los conteos llevan a su pestaña (F2, F17)', async () => {
    const { elemento, http, estable } = await abrir();
    http.expectOne((peticion) => peticion.url === '/api/v1/dashboard').flush({
      ...CON_UN_CORTE,
      trabajoPendiente: [
        { tipo: 'LIQUIDACIONES_POR_DECIDIR', bancoId: 1, corteId: 7, cantidad: 2 },
        { tipo: 'LIQUIDACIONES_SIN_PAGO', bancoId: 1, corteId: 7, cantidad: 1 },
      ],
    });
    await estable();
    http.match(() => true);
    const tareas = elemento.querySelector('[aria-labelledby="titulo-pendiente"]') as HTMLElement;
    expect(tareas.textContent).toContain('2 liquidaciones por decidir');
    expect(tareas.textContent).toContain('1 liquidación sin su pago');
    expect(tareas.textContent).not.toContain('que no están en esta lista');
    expect(Array.from(tareas.querySelectorAll('a')).map((enlace) => [enlace.textContent?.trim(), enlace.getAttribute('href')])).toEqual([
      ['Ir al estado de cuenta', '/cortes/7/estado-cuenta'],
      ['Ver qué hacer', '/cortes/7/estado-cuenta'],
    ]);
    const conteos = Array.from(elemento.querySelectorAll('.salud tbody td.numero'));
    expect(conteos.map((conteo) => conteo.querySelector('a')?.getAttribute('href') ?? null)).toEqual(['/cortes/7/errores', null, null]);
    expect(conteos.map((conteo) => conteo.textContent?.trim())).toEqual(['5', '0', '0']);
  });

  it('CP-RNF070-332 el semáforo dice por qué no está en verde, y en verde no dice nada (F16)', async () => {
    const { elemento, http, estable } = await abrir();
    const tarjeta = CON_UN_CORTE.tarjetas[0];
    http.expectOne((peticion) => peticion.url === '/api/v1/dashboard').flush({
      ...CON_UN_CORTE,
      tarjetas: [
        { ...tarjeta, semaforo: 'ROJO', causaSemaforo: 'CORRIDA_FALLIDA' },
        { ...tarjeta, bancoId: 2, semaforo: 'ROJO', causaSemaforo: 'NO_CUADRA' },
        { ...tarjeta, bancoId: 3, causaSemaforo: 'SIN_CORRIDA' },
        { ...tarjeta, bancoId: 4 },
        { ...tarjeta, bancoId: 5, semaforo: 'VERDE', causaSemaforo: null },
      ],
    });
    await estable();
    const causas = Array.from(elemento.querySelectorAll('tbody tr')).map((fila) => fila.querySelector('.causa')?.textContent ?? null);
    expect(causas).toEqual(['La última corrida falló', 'La última corrida no cuadra', 'Aún no tiene una corrida completada', 'Quedan errores abiertos', null]);
  });
});
