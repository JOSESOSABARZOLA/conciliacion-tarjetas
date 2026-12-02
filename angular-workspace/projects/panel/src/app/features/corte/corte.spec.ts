import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Banco, CorteDetalle } from '../../core/api/contrato';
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

async function abrir() {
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
  http.expectOne('/api/v1/cortes/7').flush(CORTE);
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, http, elemento: fixture.nativeElement as HTMLElement };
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
