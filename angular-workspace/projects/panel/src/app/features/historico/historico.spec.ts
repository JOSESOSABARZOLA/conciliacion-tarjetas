import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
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
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;
    // Como las demás listas: al abrir se ve lo más reciente, sin pulsar nada (F20 del cierre)
    http.expectOne('/api/v1/historico?page=0&size=50&sort=fecha,desc').flush(pagina([ELEMENTO]));
    await fixture.whenStable();
    fixture.detectChanges();

    const fila = elemento.querySelector('tbody tr') as HTMLElement;
    expect(fila.textContent).toContain('Exportable');
    expect(fila.textContent).toContain('Diners Club');
    expect(Array.from(fila.querySelectorAll('a')).map((a) => a.getAttribute('href'))).toEqual(['/cortes/7/exportables']);
    expect(elemento.querySelector('.total[role="status"]')?.textContent).toContain('1 resultado');
    // El original se descarga con su nombre, por el servicio de descargas
    (Array.from(fila.querySelectorAll('button')).find((b) => b.textContent?.includes('Descargar el original')) as HTMLButtonElement).click();
    http.expectOne('/api/v1/exportables/4/archivo').flush(new Blob(['x']));
    await new Promise((listo) => setTimeout(listo, 0));

    const componente = fixture.componentInstance as unknown as {
      filtros: { patchValue(valor: object): void };
    };
    componente.filtros.patchValue({ tipo: 'EXPORTACION', texto: ' 2026-11 ' });
    // El texto se aplica con Intro o al salir del campo
    elemento.querySelector('input[formControlName="texto"]')?.dispatchEvent(new Event('change'));
    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    expect(busqueda.request.params.get('tipo')).toBe('EXPORTACION');
    expect(busqueda.request.params.get('q')).toBe('2026-11');
    busqueda.flush(pagina([{ ...ELEMENTO, tipo: 'EXPORTACION', id: 21, estado: 'GENERADA' }]));
    await fixture.whenStable();
    fixture.detectChanges();

    // Sin rol que opere, la exportación al ERP se abre, pero su archivo no se descarga.
    const acciones = Array.from(elemento.querySelectorAll('tbody tr a, tbody tr button')).map((a) => a.textContent?.trim());
    expect(acciones).toEqual(['Abrir']);
    const excel = Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes('Descargar en Excel')) as HTMLButtonElement;
    excel.click();
    expect(http.expectOne('/api/v1/historico/export.xlsx?tipo=EXPORTACION&q=2026-11').request.responseType).toBe('blob');
  });

  it('CP-RNF070-322 «Abrir» lleva a ese archivo y a esa corrida, no solo a su lista (F45)', async () => {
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
    http.expectOne('/api/v1/historico?page=0&size=50&sort=fecha,desc').flush(
      pagina([
        { ...ELEMENTO, tipo: 'ARCHIVO', id: 31, corteId: null, estado: 'VALIDADO' },
        { ...ELEMENTO, tipo: 'CORRIDA', id: 15, estado: 'COMPLETADA' },
      ]),
    );
    await fixture.whenStable();
    fixture.detectChanges();
    const enlaces = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody a'));
    expect(enlaces.map((enlace) => enlace.getAttribute('href'))).toEqual(['/ingesta?archivo=31', '/cortes/7?corrida=15']);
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
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;
    // Como las demás listas: al abrir se ve lo más reciente, sin pulsar nada (F20 del cierre)
    http.expectOne('/api/v1/historico?page=0&size=50&sort=fecha,desc').flush(pagina([ELEMENTO]));
    await fixture.whenStable();
    fixture.detectChanges();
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
    // El texto se aplica con Intro o al salir del campo
    elemento.querySelector('input[formControlName="texto"]')?.dispatchEvent(new Event('change'));
    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    expect(busqueda.request.params.get('estado')).toBe('DEPOSITADA');
    busqueda.flush(pagina([]));

    // Al cambiar de tipo, el estado vuelve a «Todos los estados»
    componente.filtros.patchValue({ tipo: '' });
    expect(componente.filtros.controls.estado.value).toBe('');
    expect(componente.filtros.controls.estado.disabled).toBe(true);
  });

  it('CP-RNF070-134 la búsqueda va a la dirección y, al volver con ella, se repite (UXD-24)', async () => {
    await TestBed.configureTestingModule({
      imports: [Historico],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Sesion, useValue: { tieneRol: () => false } },
      ],
    }).compileComponents();
    await TestBed.inject(Router).navigateByUrl('/?tipo=EXPORTACION&estado=DEPOSITADA&texto=2026-11&page=2');
    const fixture = TestBed.createComponent(Historico);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([]);
    await fixture.whenStable();
    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    expect(busqueda.request.params.get('tipo')).toBe('EXPORTACION');
    expect(busqueda.request.params.get('estado')).toBe('DEPOSITADA');
    expect(busqueda.request.params.get('q')).toBe('2026-11');
    expect(busqueda.request.params.get('page')).toBe('2');
  });

  it('CP-RNF070-308 si se cambian los filtros deprisa, la respuesta de una búsqueda anterior no pisa la última (F20)', async () => {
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
    const primera = http.expectOne((peticion) => peticion.url === '/api/v1/historico');
    const pantalla = fixture.componentInstance as unknown as { filtros: { patchValue(valor: object): void }; buscar(): Promise<void> };
    pantalla.filtros.patchValue({ texto: 'nuevo' });
    void pantalla.buscar();
    const segunda = http.expectOne((peticion) => peticion.url === '/api/v1/historico' && peticion.params.get('q') === 'nuevo');
    segunda.flush(pagina([{ ...ELEMENTO, id: 99 }]));
    primera.flush(pagina([ELEMENTO]));
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('tbody tr')?.textContent).toContain('99');
  });
});
