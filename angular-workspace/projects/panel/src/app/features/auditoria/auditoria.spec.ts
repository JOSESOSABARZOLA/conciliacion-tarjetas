import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { DetalleDeEventoDeAuditoria, EventoDeAuditoria, Pagina } from '../../core/api/contrato';
import { Auditoria } from './auditoria';

const EVENTO: EventoDeAuditoria = {
  id: 31,
  createdAt: '2026-12-03T15:00:00Z',
  usuario: 'Analista de pruebas',
  bancoId: 1,
  accion: 'EXPORT_GENERADA',
  accionDescripcion: 'Exportación generada',
  tabla: 'exportaciones_erp',
  registroId: 21,
};

function pagina(contenido: EventoDeAuditoria[]): Pagina<EventoDeAuditoria> {
  return { content: contenido, page: 0, size: 50, totalElements: contenido.length, totalPages: 1 };
}

async function abrir() {
  await TestBed.configureTestingModule({
    imports: [Auditoria],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  const fixture = TestBed.createComponent(Auditoria);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([
    { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
  ]);
  http.expectOne('/api/v1/usuarios/nombres').flush([{ id: 5, nombre: 'Analista de pruebas' }]);
  http.expectOne('/api/v1/auditoria/acciones').flush({
    acciones: [
      { codigo: 'EXPORT_GENERADA', descripcion: 'Archivo al ERP generado' },
      { codigo: 'SOBRANTE_DERIVADO', descripcion: 'Sobrante derivado' },
    ],
  });
  await fixture.whenStable();
  await fixture.whenStable();
  http.expectOne('/api/v1/auditoria?page=0&size=50&sort=createdAt,desc').flush(pagina([EVENTO]));
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, http, elemento: fixture.nativeElement as HTMLElement };
}

function boton(elemento: HTMLElement, texto: string): HTMLButtonElement | undefined {
  return Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.trim() === texto);
}

describe('Auditoria', () => {
  it('CP-059-01-4 muestra quién hizo qué con su liquidador y abre el detalle con el contexto guardado', async () => {
    const { fixture, http, elemento } = await abrir();
    const fila = elemento.querySelector('tbody tr') as HTMLElement;
    expect(fila.textContent).toContain('Analista de pruebas');
    expect(fila.textContent).toContain('Diners Club');
    expect(fila.textContent).toContain('Exportación generada');
    expect(fila.textContent).toContain('exportaciones_erp #21');

    boton(fila, 'Ver detalle')?.click();
    const detalle: DetalleDeEventoDeAuditoria = {
      ...EVENTO,
      antes: null,
      despues: null,
      contexto: { hash: 'c'.repeat(64) },
    };
    http.expectOne('/api/v1/auditoria/31').flush(detalle);
    await fixture.whenStable();
    fixture.detectChanges();

    const lateral = elemento.querySelector('aside') as HTMLElement;
    expect(lateral.querySelector('.ficha')?.textContent).toContain('Huella SHA-256');
    expect(lateral.textContent).toContain('hash');
    expect(lateral.querySelector('dd .codigo')?.textContent).toBe('EXPORT_GENERADA');
    expect(lateral.textContent).toContain('c'.repeat(64));
    expect(lateral.textContent).toContain('No se guardó');
  });

  it('CP-059-01-5 filtrar por un evento lo añade a los filtros, busca y el Excel lleva los mismos', async () => {
    const { fixture, http, elemento } = await abrir();
    // «Filtrar por este evento» va en «Más acciones» de la fila (regla 6 de las tablas financieras)
    (elemento.querySelector('tbody tr [aria-label="Más acciones del evento 31"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    boton(document.body, 'Filtrar por este evento')?.click();
    await fixture.whenStable();

    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/auditoria');
    expect(busqueda.request.params.getAll('accion')).toEqual(['EXPORT_GENERADA']);
    busqueda.flush(pagina([EVENTO]));
    await fixture.whenStable();
    fixture.detectChanges();

    boton(elemento, 'Descargar en Excel')?.click();
    expect(http.expectOne('/api/v1/auditoria/export.xlsx?accion=EXPORT_GENERADA').request.responseType).toBe('blob');
    // Los filtros van a la dirección (UXD-24)
    expect(TestBed.inject(Router).url).toContain('eventos=EXPORT_GENERADA');
  });

  it('CP-RNF070-333 los eventos se eligen por su nombre, y la búsqueda y la dirección llevan su código (F15)', async () => {
    const { fixture, http, elemento } = await abrir();
    (elemento.querySelector('mat-select[formcontrolname="acciones"] .mat-mdc-select-trigger, .eventos mat-select') as HTMLElement).click();
    await fixture.whenStable();
    fixture.detectChanges();
    const opciones = Array.from(document.querySelectorAll('mat-option')) as HTMLElement[];
    expect(opciones.map((opcion) => opcion.textContent?.trim())).toEqual(['Archivo al ERP generado', 'Sobrante derivado']);
    opciones[1].click();
    await fixture.whenStable();

    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/auditoria');
    expect(busqueda.request.params.getAll('accion')).toEqual(['SOBRANTE_DERIVADO']);
    busqueda.flush(pagina([]));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(TestBed.inject(Router).url).toContain('eventos=SOBRANTE_DERIVADO');
    expect(elemento.textContent).toContain('Eventos: Sobrante derivado');
  });

  it('CP-RNF070-136 el antes y el después van en una tabla con encabezados, con lo que cambió primero (UXS-15)', async () => {
    const { fixture, http, elemento } = await abrir();
    boton(elemento.querySelector('tbody tr') as HTMLElement, 'Ver detalle')?.click();
    http.expectOne('/api/v1/auditoria/31').flush({
      ...EVENTO,
      antes: { estado: 'GENERADA', totalLineas: 5, archivo: { nombre: 'a.csv' } },
      despues: { estado: 'DEPOSITADA', totalLineas: 5, archivo: { nombre: 'a.csv' } },
      contexto: null,
    } satisfies DetalleDeEventoDeAuditoria);
    await fixture.whenStable();
    fixture.detectChanges();

    const tabla = elemento.querySelector('aside conc-comparador') as HTMLElement;
    const encabezados = Array.from(tabla.querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    expect(encabezados).toEqual(['Dato', 'Antes', 'Después', 'Resultado']);
    const filas = Array.from(tabla.querySelectorAll('tbody tr'));
    expect(filas[0].querySelector('th')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Estado estado');
    expect(filas[0].textContent).toContain('GENERADA');
    expect(filas[0].textContent).toContain('DEPOSITADA');
    expect(filas[0].textContent).toContain('Cambió');
    expect(filas[2].textContent).toContain('{"nombre":"a.csv"}');
    expect(filas[2].textContent).toContain('Igual');
    // El nombre legible y, al lado, el técnico; el que no se conoce, solo el técnico (M17)
    expect(filas[1].querySelector('th')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Total de líneas totalLineas');
    expect(filas[2].querySelector('th')?.textContent?.trim()).toBe('archivo');
  });
});

