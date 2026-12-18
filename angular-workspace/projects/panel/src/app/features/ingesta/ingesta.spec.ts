import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { provideRouter, Router } from '@angular/router';
import { ArchivoRecibido, Pagina } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Ingesta } from './ingesta';

const REPORTE: ArchivoRecibido = {
  id: 9,
  bancoId: null,
  bankPackId: 2,
  tipo: 'PARTIDAS_ABIERTAS_ERP',
  origen: 'CARGA_MANUAL',
  descargaRpaId: null,
  nombreOriginal: 'reporte-bc.xlsx',
  hashSha256: 'a'.repeat(64),
  tamanoBytes: 2048,
  archivoPadreId: null,
  estado: 'PROCESADO',
  errorDetalle: null,
  totalRegistros: 21,
  totalMonto: '3456.70',
  recibidoAt: '2026-12-01T10:00:00-05:00',
  procesadoAt: '2026-12-01T10:00:02-05:00',
  cargadoPor: 'Prueba ANALISTA',
  corridaIds: [4],
};

function pagina(contenido: ArchivoRecibido[]): Pagina<ArchivoRecibido> {
  return { content: contenido, page: 0, size: 25, totalElements: contenido.length, totalPages: 1 };
}

describe('Ingesta', () => {
  it('CP-002-01-5 lista los archivos con las cifras del backend y filtra por tipo en el servidor', async () => {
    await TestBed.configureTestingModule({
      imports: [Ingesta],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Sesion, useValue: { tieneRol: () => true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Ingesta);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([]);
    await fixture.whenStable();
    http.expectOne((peticion) => peticion.url === '/api/v1/archivos').flush(pagina([REPORTE]));
    await fixture.whenStable();
    fixture.detectChanges();

    const fila = (fixture.nativeElement as HTMLElement).querySelector('tbody tr') as HTMLElement;
    expect(fila.textContent).toContain('reporte-bc.xlsx');
    expect(fila.textContent).toContain('ERP (pack común)');
    expect(fila.textContent).toContain('USD 3.456,70');

    // El filtro va a la dirección y la dirección pide la página (UXD-24)
    (fixture.componentInstance as unknown as { filtros: FormGroup }).filtros.patchValue({ tipo: 'LIQUIDACION' });
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/?tipo=LIQUIDACION');
    const filtrada = http.expectOne((peticion) => peticion.url === '/api/v1/archivos');
    expect(filtrada.request.params.get('tipo')).toBe('LIQUIDACION');
    expect(filtrada.request.params.get('page')).toBe('0');
    expect(filtrada.request.params.get('size')).toBe('50');
  });
});
