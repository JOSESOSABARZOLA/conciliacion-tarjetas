import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { provideRouter } from '@angular/router';
import { Pagina, TransaccionDelCorte } from '../../core/api/contrato';
import { TransaccionesDelCorte } from './transacciones-del-corte';

const VOUCHER: TransaccionDelCorte = {
  transaccionId: 501,
  liquidacion: '000123',
  voucher: '004512',
  lote: '0007',
  autorizacion: 'A1B2C3',
  marca: 'DINERS',
  valorBruto: '125.40',
  comision: '5.02',
  estado: 'CONCILIADA',
  numeroDiarioAx: null,
};

const UNA_PAGINA: Pagina<TransaccionDelCorte> = {
  content: [VOUCHER, { ...VOUCHER, transaccionId: 502, voucher: null, comision: null, estado: 'NO_CUADRADA' }],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

async function abrir() {
  await TestBed.configureTestingModule({
    imports: [TransaccionesDelCorte],
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
  }).compileComponents();
  const fixture = TestBed.createComponent(TransaccionesDelCorte);
  fixture.componentRef.setInput('corteId', 7);
  fixture.componentRef.setInput('marcas', ['DINERS', 'DISCOVER']);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  return { fixture, http, estable, elemento: fixture.nativeElement as HTMLElement };
}

const delCorte = (peticion: { url: string }) => peticion.url === '/api/v1/cortes/7/transacciones';

describe('TransaccionesDelCorte', () => {
  it('CP-051-02-2 pide la primera página por voucher ascendente y muestra cada voucher con su estado', async () => {
    const { http, estable, elemento } = await abrir();

    const primera = http.expectOne(delCorte);
    expect(primera.request.params.get('page')).toBe('0');
    expect(primera.request.params.get('size')).toBe('50');
    expect(primera.request.params.get('sort')).toBe('voucher,asc');
    expect(primera.request.params.has('estado')).toBe(false);
    primera.flush(UNA_PAGINA);
    await estable();

    const filas = elemento.querySelectorAll('tbody tr');
    expect(filas.length).toBe(2);
    expect(filas[0].textContent).toContain('004512');
    expect(filas[0].textContent).toContain('USD 125,40');
    expect(filas[0].textContent).toContain('Conciliado');
    expect(filas[1].textContent).toContain('Con error');
    expect(elemento.querySelector('caption')?.textContent).toContain('(2)');
  });

  it('CP-024-01-10 los filtros piden la página 0 con sus valores y la exportación lleva los mismos', async () => {
    const { fixture, http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();

    const filtros = (fixture.componentInstance as unknown as { filtros: FormGroup }).filtros;
    filtros.patchValue({ estados: ['CONCILIADA', 'NO_CUADRADA'], marca: 'DINERS', texto: ' 4512 ' });
    await new Promise((resolver) => setTimeout(resolver, 350));

    const filtrada = http.expectOne(delCorte);
    expect(filtrada.request.params.get('estado')).toBe('CONCILIADA,NO_CUADRADA');
    expect(filtrada.request.params.get('marca')).toBe('DINERS');
    expect(filtrada.request.params.get('q')).toBe('4512');
    expect(filtrada.request.params.get('page')).toBe('0');
    filtrada.flush({ ...UNA_PAGINA, content: [], totalElements: 0, totalPages: 0 });
    await estable();

    expect(elemento.textContent).toContain('Ningún voucher con estos filtros.');
    const exportar = Array.from(elemento.querySelectorAll('a')).find((enlace) =>
      enlace.textContent?.includes('Exportar a Excel'),
    ) as HTMLAnchorElement;
    expect(exportar.getAttribute('href')).toBe(
      '/api/v1/cortes/7/transacciones/export.xlsx?estado=CONCILIADA,NO_CUADRADA&marca=DINERS&q=4512',
    );
  });

  it('CP-051-01-1 ver detalle lleva a la página del voucher, por su id (SCR-007; AP-302)', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();

    const enlaces = Array.from(elemento.querySelectorAll<HTMLAnchorElement>('tbody tr a')).filter((enlace) =>
      enlace.textContent?.includes('Ver detalle'),
    );
    expect(enlaces.map((enlace) => enlace.getAttribute('href'))).toEqual(['/cortes/7/vouchers/501', '/cortes/7/vouchers/502']);
    expect(enlaces[0].getAttribute('aria-label')).toBe('Ver el detalle del voucher 004512');
  });
});
