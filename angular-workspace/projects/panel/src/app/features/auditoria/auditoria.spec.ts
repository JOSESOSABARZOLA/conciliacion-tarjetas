import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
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
  await fixture.whenStable();
  await fixture.whenStable();
  http.expectOne('/api/v1/auditoria?page=0&size=50').flush(pagina([EVENTO]));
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
    expect(lateral.textContent).toContain('hash');
    expect(lateral.textContent).toContain('c'.repeat(64));
    expect(lateral.textContent).toContain('No se guardó');
  });

  it('CP-059-01-5 filtrar por un evento lo añade a los filtros, busca y el Excel lleva los mismos', async () => {
    const { fixture, http, elemento } = await abrir();
    boton(elemento.querySelector('tbody tr') as HTMLElement, 'Filtrar por este evento')?.click();

    const busqueda = http.expectOne((peticion) => peticion.url === '/api/v1/auditoria');
    expect(busqueda.request.params.getAll('accion')).toEqual(['EXPORT_GENERADA']);
    busqueda.flush(pagina([EVENTO]));
    await fixture.whenStable();
    fixture.detectChanges();

    const excel = elemento.querySelector('a[download]') as HTMLAnchorElement;
    expect(excel.getAttribute('href')).toBe('/api/v1/auditoria/export.xlsx?accion=EXPORT_GENERADA');
  });
});
