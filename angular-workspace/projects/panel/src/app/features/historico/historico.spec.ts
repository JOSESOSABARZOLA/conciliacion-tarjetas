import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ElementoDelHistorico, Pagina } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Historico } from './historico';

const ELEMENTO: ElementoDelHistorico = {
  tipo: 'EXPORTABLE',
  id: 4,
  bancoId: 1,
  corteId: 7,
  fecha: '2026-12-03',
  estado: 'GENERADO',
  resumen: 'Excel de lo conciliado del periodo 2026-11-18 a 2026-11-24: 14 filas',
  depuradoAt: null,
};

function pagina(contenido: ElementoDelHistorico[]): Pagina<ElementoDelHistorico> {
  return { content: contenido, page: 0, size: 50, totalElements: contenido.length, totalPages: 1 };
}

describe('Historico', () => {
  it('CP-053-01-3 busca con los filtros, abre cada elemento según su tipo y el Excel lleva los mismos filtros', async () => {
    await TestBed.configureTestingModule({
      imports: [Historico],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Sesion, useValue: { tieneRol: () => false } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Historico);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([
      { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
    ]);
    await fixture.whenStable();
    http.expectOne('/api/v1/historico?page=0&size=50').flush(pagina([ELEMENTO]));
    await fixture.whenStable();
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    const fila = elemento.querySelector('tbody tr') as HTMLElement;
    expect(fila.textContent).toContain('Exportable');
    expect(fila.textContent).toContain('Diners Club');
    const enlaces = Array.from(fila.querySelectorAll('a')).map((a) => a.getAttribute('href'));
    expect(enlaces).toEqual(['/cortes/7/exportables', '/api/v1/exportables/4/archivo']);

    const componente = fixture.componentInstance as unknown as {
      filtros: { patchValue(valor: object): void };
    };
    componente.filtros.patchValue({ tipo: 'EXPORTACION', texto: ' 2026-11 ' });
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    expect(busqueda.request.params.get('tipo')).toBe('EXPORTACION');
    expect(busqueda.request.params.get('q')).toBe('2026-11');
    busqueda.flush(pagina([{ ...ELEMENTO, tipo: 'EXPORTACION', id: 21, estado: 'GENERADA' }]));
    await fixture.whenStable();
    fixture.detectChanges();

    const excel = elemento.querySelector('a[download]:not([mat-button])') as HTMLAnchorElement;
    expect(excel.getAttribute('href')).toBe('/api/v1/historico/export.xlsx?tipo=EXPORTACION&q=2026-11');
    // Sin rol que opere, la exportación al ERP se abre, pero su archivo no se descarga.
    const acciones = Array.from(elemento.querySelectorAll('tbody tr a')).map((a) => a.textContent?.trim());
    expect(acciones).toEqual(['Abrir']);
  });

  it('CP-RNF070-48 el estado se elige de la lista del tipo; sin tipo no se filtra por estado', async () => {
    await TestBed.configureTestingModule({
      imports: [Historico],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Sesion, useValue: { tieneRol: () => false } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Historico);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([]);
    await fixture.whenStable();
    http.expectOne('/api/v1/historico?page=0&size=50').flush(pagina([ELEMENTO]));
    await fixture.whenStable();
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;
    const componente = fixture.componentInstance as unknown as {
      filtros: { patchValue(valor: object): void; controls: { estado: { disabled: boolean; value: string } } };
      estadosDelTipo(): { codigo: string; nombre: string }[];
    };

    expect(componente.filtros.controls.estado.disabled).toBe(true);
    expect(elemento.querySelector('mat-hint')?.textContent).toBe('Elija antes un tipo');

    componente.filtros.patchValue({ tipo: 'EXPORTACION' });
    componente.filtros.patchValue({ estado: 'DEPOSITADA' });
    fixture.detectChanges();
    expect(componente.estadosDelTipo().map((estado) => estado.nombre)).toEqual([
      'Generado',
      'Entregado al ERP',
      'Contabilizado',
      'Rechazado por el ERP',
      'Anulado',
    ]);
    expect(elemento.querySelector('mat-hint')).toBeNull();
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    expect(busqueda.request.params.get('estado')).toBe('DEPOSITADA');
    busqueda.flush(pagina([]));

    // Al cambiar de tipo, el estado vuelve a «Todos los estados»
    componente.filtros.patchValue({ tipo: '' });
    expect(componente.filtros.controls.estado.value).toBe('');
    expect(componente.filtros.controls.estado.disabled).toBe(true);
  });
});

