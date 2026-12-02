import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Banco, CorteDetalle, Progreso } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Corte } from './corte';

const DINERS: Banco = { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] };

const CORTE: CorteDetalle = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-25',
  fechaHasta: '2026-12-01',
  estado: 'ABIERTO',
  estadoCorte: 'ABIERTO',
  transitoria: null,
  numeroDiarioAx: [],
  liquidaciones: [{ numeroLiquidacion: '000123', fechaCorte: '2026-11-30' }],
  checklistCierre: {
    erroresAbiertos: 5,
    debilesPendientes: 0,
    sobrantesSinExportar: 0,
    exportacionesContabilizadas: false,
    transitoriaCero: null,
  },
  corridas: [
    {
      id: 12,
      bancoId: 1,
      corteId: 7,
      tipo: 'CONCILIACION',
      estado: 'COMPLETADA',
      iniciadaAt: '2026-12-01T10:00:00-05:00',
      finalizadaAt: '2026-12-01T10:00:20-05:00',
      cuadra: true,
      pctCruce: '73.68',
    },
  ],
};

async function abrir(corte: CorteDetalle = CORTE) {
  await TestBed.configureTestingModule({
    imports: [Corte],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { tieneRol: () => true } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Corte);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([DINERS]);
  await fixture.whenStable();
  http.expectOne('/api/v1/cortes/7').flush(corte);
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, http, elemento: fixture.nativeElement as HTMLElement };
}

const EN_CURSO: CorteDetalle = {
  ...CORTE,
  corridas: [
    {
      ...CORTE.corridas[0],
      id: 13,
      estado: 'EN_EJECUCION',
      finalizadaAt: null,
      cuadra: null,
      pctCruce: null,
    },
    ...CORTE.corridas,
  ],
};

function progreso(cambios: Partial<Progreso>): Progreso {
  return {
    corridaId: 13,
    estado: 'EN_EJECUCION',
    paso: 'CRUZAR',
    pasoEtiqueta: 'Cruzar con las cuentas por cobrar',
    procesados: 120,
    total: 400,
    porcentaje: 30,
    etaSegundos: 14,
    iniciadaAt: '2026-12-01T10:05:00-05:00',
    actualizadoAt: '2026-12-01T10:05:06-05:00',
    error: null,
    ...cambios,
  };
}

describe('Corte', () => {
  it('CP-024-01-6 muestra el historial con el resultado de cada corrida y lo que falta para cerrar', async () => {
    const { elemento } = await abrir();

    expect(elemento.querySelector('h1')?.textContent).toContain('Diners Club');
    const historial = elemento.querySelectorAll('table')[0] as HTMLTableElement;
    expect(historial.textContent).toContain('Total');
    expect(historial.textContent).toContain('Cuadra · 73.68 % de cruce');
    expect(elemento.textContent).toContain('Sin calcular');
    expect(elemento.querySelectorAll('table')[1]?.textContent).toContain('000123');
    const resumen = Array.from(elemento.querySelectorAll('a')).find((enlace) =>
      enlace.textContent?.includes('Descargar resumen'),
    );
    expect(resumen?.getAttribute('href')).toBe('/api/v1/corridas/12/resumen.xlsx');
  });

  it('CP-026-01-5 mientras la corrida está en curso muestra su paso, n de m, el porcentaje y lo que falta', async () => {
    const { fixture, http, elemento } = await abrir(EN_CURSO);

    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({}));
    await fixture.whenStable();
    fixture.detectChanges();

    const avance = elemento.querySelector('[aria-labelledby="titulo-avance"]') as HTMLElement;
    expect(avance.textContent).toContain('Cruzar con las cuentas por cobrar: 120 de 400 · 30 %');
    expect(avance.textContent).toContain('faltan unos 14 s');
    expect(avance.querySelector('mat-progress-bar')?.getAttribute('aria-valuenow')).toBe('30');
    const conciliar = Array.from(elemento.querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Conciliar'),
    ) as HTMLButtonElement;
    expect(conciliar.disabled).toBe(true);
  });

  it('CP-026-01-6 cuando la corrida termina deja de sondear y vuelve a leer el corte', async () => {
    const { fixture, http } = await abrir(EN_CURSO);

    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({ estado: 'COMPLETADA', porcentaje: 100 }));
    await fixture.whenStable();

    http.expectOne('/api/v1/cortes/7').flush(CORTE);
  });

  it('CP-026-01-7 si la última corrida falló, dice en qué paso y por qué, y que nada se contabilizó', async () => {
    const fallido: CorteDetalle = {
      ...CORTE,
      corridas: [{ ...EN_CURSO.corridas[0], estado: 'FALLIDA', finalizadaAt: '2026-12-01T10:06:00-05:00' }],
    };
    const { fixture, http, elemento } = await abrir(fallido);

    http
      .expectOne('/api/v1/corridas/13/progreso')
      .flush(progreso({ estado: 'FALLIDA', etaSegundos: null, error: 'Falló un paso del job: LecturaNoValida' }));
    await fixture.whenStable();
    fixture.detectChanges();

    const aviso = elemento.querySelector('section[role="alert"]') as HTMLElement;
    expect(aviso.textContent).toContain('En el paso «Cruzar con las cuentas por cobrar»: Falló un paso del job');
    expect(aviso.textContent).toContain('Nada se contabilizó');
  });

  it('CP-019-01-3 conciliar lanza la corrida del corte y vuelve a leerlo', async () => {
    const { fixture, http, elemento } = await abrir();
    const conciliar = Array.from(elemento.querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Conciliar'),
    ) as HTMLButtonElement;
    conciliar.click();

    const lanzar = http.expectOne('/api/v1/corridas');
    expect(lanzar.request.body).toEqual({ bancoId: 1, corteId: 7 });
    lanzar.flush({ corridaId: 13, estado: 'EN_EJECUCION' });
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7').flush(CORTE);
  });
});
