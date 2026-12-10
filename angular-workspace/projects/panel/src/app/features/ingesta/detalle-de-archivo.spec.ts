import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ArchivoRecibido } from '../../core/api/contrato';
import { DatosDelDetalle, DetalleDeArchivo } from './detalle-de-archivo';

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

async function abrir(puedeAnular: boolean) {
  const cerrar = vi.fn();
  await TestBed.configureTestingModule({
    imports: [DetalleDeArchivo],
    providers: [provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  const fixture = TestBed.createComponent(DetalleDeArchivo);
  fixture.componentRef.setInput('datos', { archivo: ENTREGA, liquidador: 'Diners Club', puedeAnular } as DatosDelDetalle);
  fixture.componentInstance.anulado.subscribe(cerrar);
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, elemento: fixture.nativeElement as HTMLElement, cerrar };
}

describe('DetalleDeArchivo', () => {
  it('AP-219 anula con el motivo, sin recargar la página, y avisa a la lista', async () => {
    const { fixture, elemento, cerrar } = await abrir(true);
    expect(elemento.querySelector('a[download]')?.getAttribute('href')).toBe('/api/v1/archivos/5/contenido');
    const motivo = elemento.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = '  Semana equivocada  ';
    motivo.dispatchEvent(new Event('input'));

    const envio = new Event('submit', { cancelable: true });
    elemento.querySelector('form')?.dispatchEvent(envio);

    expect(envio.defaultPrevented).toBe(true);
    const anular = TestBed.inject(HttpTestingController).expectOne('/api/v1/archivos/5/anular');
    expect(anular.request.body).toEqual({ motivo: 'Semana equivocada' });
    anular.flush({ ...ENTREGA, estado: 'ANULADO' });
    await fixture.whenStable();
    expect(cerrar).toHaveBeenCalled();
  });

  it('CP-015-03-5 el detalle muestra las filas observadas o apartadas, con su motivo y su contenido tal como llegó', async () => {
    const { fixture, elemento } = await abrir(false);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/archivos/5/filas-observadas')
      .flush({
        archivoId: 5,
        nombre: 'entrega.zip',
        estado: 'PROCESADO',
        motivoDelRechazo: null,
        total: 1,
        filas: [
          {
            fila: 12,
            tipo: 'OBSERVADA',
            motivo: 'Hay datos en la columna 33, que no tiene título en la cabecera',
            contenido: [
              { columna: 'EUN5NU', valor: '2' },
              { columna: 'Columna 33', valor: 'DATO-SUELTO' },
            ],
          },
        ],
      });
    await fixture.whenStable();
    fixture.detectChanges();

    const tabla = elemento.querySelector('section table') as HTMLElement;
    expect(tabla.textContent).toContain('12');
    expect(tabla.textContent).toContain('Observada');
    expect(tabla.textContent).toContain('no tiene título en la cabecera');
    expect(tabla.textContent).toContain('EUN5NU: 2; Columna 33: DATO-SUELTO');
  });

  it('AP-321 dice qué deja inválido anular: los vales y las liquidaciones de una entrega', async () => {
    const { elemento } = await abrir(true);
    const aviso = elemento.querySelector('form.anulacion')?.textContent ?? '';
    expect(aviso).toContain('ya no se usa para nada');
    expect(aviso).toContain('sus vales y sus liquidaciones quedan anulados');
    expect(aviso).toContain('el mismo archivo se puede volver a subir');
  });
  it('AP-219 sin motivo no anula, y un rol que no opera no ve la anulación', async () => {
    const { elemento } = await abrir(true);
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    TestBed.inject(HttpTestingController).expectNone('/api/v1/archivos/5/anular');

    TestBed.resetTestingModule();
    const { elemento: deAuditor } = await abrir(false);
    expect(deAuditor.querySelector('form')).toBeNull();
    expect(deAuditor.querySelector('a[download]')).not.toBeNull();
  });
});
