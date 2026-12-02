import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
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
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MAT_DIALOG_DATA, useValue: { archivo: ENTREGA, liquidador: 'Diners Club', puedeAnular } as DatosDelDetalle },
      { provide: MatDialogRef, useValue: { close: cerrar } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(DetalleDeArchivo);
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
    expect(cerrar).toHaveBeenCalledWith(true);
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
