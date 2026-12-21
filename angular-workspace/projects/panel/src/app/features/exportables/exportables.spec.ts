import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Exportable, Pagina } from '../../core/api/contrato';
import { Exportables } from './exportables';

const PAGINA: Pagina<Exportable> = {
  content: [
    {
      id: 3,
      tipo: 'ERRORES_NO_CRUZADOS',
      bancoId: 1,
      periodo: '2026-11-16 a 2026-11-30',
      corridaId: 12,
      totalFilas: 4,
      hash: 'b'.repeat(64),
      generadoAt: '2026-12-03T15:00:00Z',
      generadoPor: 'Analista de pruebas',
    },
  ],
  page: 0,
  size: 50,
  totalElements: 1,
  totalPages: 1,
};

describe('Exportables', () => {
  it('CP-052-01-2 ofrece las dos descargas del corte y muestra el historial del liquidador con su huella', async () => {
    await TestBed.configureTestingModule({
      imports: [Exportables],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Exportables);
    fixture.componentRef.setInput('corteId', '7');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/cortes/7').flush({ corteId: 7, bancoId: 1, fechaDesde: '2026-11-16', fechaHasta: '2026-11-30', valesDesde: '2026-11-17', valesHasta: '2026-11-29' });
    await fixture.whenStable();
    const historial = http.expectOne((peticion) => peticion.url === '/api/v1/exportables');
    expect(historial.request.params.get('bancoId')).toBe('1');
    historial.flush(PAGINA);
    await fixture.whenStable();
    fixture.detectChanges();

    const elemento = fixture.nativeElement as HTMLElement;
    // Las dos descargas, como botones que dicen qué descargan y en qué formato (UXC-31)
    const botones = Array.from(elemento.querySelectorAll('conc-barra-de-descargas button')).map((b) => b.textContent?.trim());
    expect(botones).toEqual(['Descargar lo conciliado (Excel)', 'Descargar los errores (Excel)']);
    const texto = elemento.textContent ?? '';
    // El liquidador y el periodo del corte los dice la banda de contexto; el título es corto (UXC-37, F25)
    expect(elemento.querySelector('h1')?.textContent?.trim()).toBe('Exportables');
    expect(texto).not.toContain('Corte del');
    expect(texto).toContain('Errores y no cruzados');
    expect(elemento.querySelector('conc-copiable')).not.toBeNull();

    // Descargar pide el Excel al servidor y vuelve a leer el historial, donde queda archivado
    (elemento.querySelector('conc-barra-de-descargas button') as HTMLButtonElement).click();
    const conciliado = http.expectOne('/api/v1/cortes/7/exportables/conciliado.xlsx');
    expect(conciliado.request.responseType).toBe('blob');
    conciliado.flush(new Blob(['x']));
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne((peticion) => peticion.url === '/api/v1/exportables').flush(PAGINA);
    await fixture.whenStable();
  });

  it('CP-RNF070-133 volver a descargar un archivado pide sus bytes y, si falla, lo explica junto a su fila', async () => {
    await TestBed.configureTestingModule({
      imports: [Exportables],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Exportables);
    fixture.componentRef.setInput('corteId', '7');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/cortes/7').flush({ corteId: 7, bancoId: 1, fechaDesde: '2026-11-16', fechaHasta: '2026-11-30', valesDesde: '2026-11-17', valesHasta: '2026-11-29' });
    await fixture.whenStable();
    http.expectOne((peticion) => peticion.url === '/api/v1/exportables').flush(PAGINA);
    await fixture.whenStable();
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    const boton = Array.from(elemento.querySelectorAll('tbody button')).find((b) => b.textContent?.includes('Volver a descargar')) as HTMLButtonElement;
    boton.click();
    http.expectOne('/api/v1/exportables/3/archivo').flush(new Blob(['{}']), { status: 409, statusText: 'Conflicto' });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(elemento.querySelector('tr.error-de-fila conc-diagnostico')).not.toBeNull();
  });
});
