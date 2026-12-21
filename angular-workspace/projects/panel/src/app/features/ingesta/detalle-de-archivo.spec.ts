import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ArchivoRecibido } from '../../core/api/contrato';
import { MatDialog } from '@angular/material/dialog';
import { from } from 'rxjs';
import { DatosDeJustificacion } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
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

async function abrir(puedeAnular: boolean, archivo: ArchivoRecibido = ENTREGA, motivoDelDialogo = 'Semana equivocada') {
  const cerrar = vi.fn();
  // El diálogo común: se simula que la persona escribe el motivo y confirma, y la acción de la pantalla se ejecuta
  const abrirDialogo = vi.fn((_componente: unknown, configuracion: { data: DatosDeJustificacion }) => ({
    afterClosed: () => from(configuracion.data.guardar!(motivoDelDialogo).then(() => motivoDelDialogo)),
  }));
  await TestBed.configureTestingModule({
    imports: [DetalleDeArchivo],
    providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MatDialog, useValue: { open: abrirDialogo, openDialogs: [] } }],
  }).compileComponents();
  const fixture = TestBed.createComponent(DetalleDeArchivo);
  fixture.componentRef.setInput('datos', { archivo, liquidador: 'Diners Club', tipo: 'Liquidación del liquidador', puedeAnular } as DatosDelDetalle);
  fixture.componentInstance.anulado.subscribe(cerrar);
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, elemento: fixture.nativeElement as HTMLElement, cerrar, abrirDialogo };
}

describe('DetalleDeArchivo', () => {
  it('AP-219 anula con el diálogo común: pide el motivo, lo envía y avisa a la lista (UXC-10)', async () => {
    const { fixture, elemento, cerrar, abrirDialogo } = await abrir(true);
    const boton = Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes('Anular el archivo')) as HTMLButtonElement;
    boton.click();
    await fixture.whenStable();

    const datos = abrirDialogo.mock.calls[0][1].data;
    expect(datos.titulo).toBe('Anular el archivo');
    expect(datos.destructiva).toBe(true);
    expect(datos.sobretitulo).toBe('entrega.zip · Liquidación del liquidador');
    expect(datos.irreversible).toBe(true);
    const anular = TestBed.inject(HttpTestingController).expectOne('/api/v1/archivos/5/anular');
    expect(anular.request.body).toEqual({ motivo: 'Semana equivocada' });
    anular.flush({ ...ENTREGA, estado: 'ANULADO' });
    await new Promise((listo) => setTimeout(listo, 0));
    expect(cerrar).toHaveBeenCalled();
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
    expect(elemento.querySelector('.descarga [role="alert"]')).not.toBeNull();
    expect(clic).not.toHaveBeenCalled();
    clic.mockRestore();
  });

  it('CP-RNF070-100 el origen y el autor van en palabras: «Recibido por SFTP» y «Recepción automática» (UXA-25)', async () => {
    const { elemento } = await abrir(false, { ...ENTREGA, origen: 'SFTP', cargadoPor: 'SISTEMA' });
    const ficha = elemento.querySelector('.ficha')?.textContent ?? '';
    expect(ficha).toContain('Recibido por SFTP');
    expect(ficha).toContain('Recepción automática');
    expect(ficha).not.toContain('SISTEMA');
    expect(ficha).toContain('4.096 bytes');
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
    const aviso = elemento.querySelector('section.anulacion')?.textContent ?? '';
    expect(aviso).toContain('ya no se usa para nada');
    expect(aviso).toContain('sus vales y sus liquidaciones quedan anulados');
    expect(aviso).toContain('el mismo archivo se puede volver a subir');
  });

  it('AP-219 un rol que no opera no ve la anulación, y sí la descarga', async () => {
    const { elemento: deAuditor } = await abrir(false);
    expect(deAuditor.querySelector('section.anulacion')).toBeNull();
    expect(deAuditor.querySelector('conc-barra-de-descargas button')).not.toBeNull();
  });
});
