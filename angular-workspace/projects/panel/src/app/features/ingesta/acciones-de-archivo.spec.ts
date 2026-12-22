import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ArchivoRecibido } from '../../core/api/contrato';
import { AccionesDeArchivo } from './acciones-de-archivo';
import { DatosDelDetalle } from './detalle-de-archivo';

const ENTREGA: ArchivoRecibido = {
  id: 5,
  bancoId: 1,
  bankPackId: 3,
  tipo: 'LIQUIDACION',
  origen: 'CARGA_MANUAL',
  descargaRpaId: null,
  nombreOriginal: 'entrega.zip',
  hashSha256: 'b'.repeat(64),
  tamanoBytes: 4096,
  archivoPadreId: null,
  estado: 'PROCESADO',
  errorDetalle: null,
  totalRegistros: null,
  totalMonto: null,
  recibidoAt: '2026-12-01T09:00:00-05:00',
  procesadoAt: null,
  cargadoPor: 'Prueba ANALISTA',
  corridaIds: [],
};

async function abrir(puedeAnular: boolean, archivo: ArchivoRecibido = ENTREGA) {
  const pedida = vi.fn();
  await TestBed.configureTestingModule({
    imports: [AccionesDeArchivo],
    providers: [provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  const fixture = TestBed.createComponent(AccionesDeArchivo);
  fixture.componentRef.setInput('datos', { archivo, liquidador: 'Diners Club', tipo: 'Liquidación del liquidador', puedeAnular } as DatosDelDetalle);
  fixture.componentInstance.anular.subscribe(pedida);
  document.body.appendChild(fixture.nativeElement);
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, elemento: fixture.nativeElement as HTMLElement, pedida };
}

/** Las acciones del archivo, al pie del panel (F45, AP-485): las mismas pruebas que tenían en el detalle. */
describe('AccionesDeArchivo', () => {
  afterEach(() => document.body.replaceChildren());

  it('AP-219 «Anular el archivo…» pide la confirmación, que va en el mismo panel (UXM-21), y no llama a la API', async () => {
    const { elemento, pedida } = await abrir(true);
    const boton = Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes('Anular el archivo')) as HTMLButtonElement;
    boton.click();
    expect(pedida).toHaveBeenCalledTimes(1);
    TestBed.inject(HttpTestingController).expectNone('/api/v1/archivos/5/anular');
  });
  it('CP-RNF070-100 el original se descarga con su nombre, y una descarga que falla se explica (UXA-21)', async () => {
    const { fixture, elemento } = await abrir(false);
    Object.assign(URL, { createObjectURL: vi.fn().mockReturnValue('blob:x'), revokeObjectURL: vi.fn() });
    const clic = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const descargar = Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes('Descargar el original')) as HTMLButtonElement;
    expect(descargar.textContent?.trim()).toBe('Descargar el original (ZIP)');

    descargar.click();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/archivos/5/contenido').flush(new Blob(['{}']), { status: 404, statusText: 'No está' });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(elemento.querySelector('conc-barra-de-descargas [role="alert"]')).not.toBeNull();
    expect(clic).not.toHaveBeenCalled();
    clic.mockRestore();
  });
  it('AP-321 dice qué deja inválido anular: los vales y las liquidaciones de una entrega', async () => {
    const { elemento } = await abrir(true);
    const boton = Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes('Anular el archivo')) as HTMLButtonElement;
    const aviso = document.getElementById(boton.getAttribute('aria-describedby') ?? '')?.textContent ?? '';
    expect(aviso).toContain('ya no se usa para nada');
    expect(aviso).toContain('sus vales y sus liquidaciones quedan anulados');
    expect(aviso).toContain('el mismo archivo se puede volver a subir');
  });
  it('AP-219 un rol que no opera no ve la anulación, y sí la descarga', async () => {
    const { elemento: deAuditor } = await abrir(false);
    expect(Array.from(deAuditor.querySelectorAll('button')).some((b) => b.textContent?.includes('Anular el archivo'))).toBe(false);
    expect(deAuditor.querySelector('conc-barra-de-descargas button')).not.toBeNull();
  });
});
