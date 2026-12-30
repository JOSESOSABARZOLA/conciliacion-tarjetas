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
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, elemento: fixture.nativeElement as HTMLElement, cerrar, abrirDialogo };
}

describe('DetalleDeArchivo', () => {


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

  it('AP-541 un archivo rechazado muestra las filas para revisar; una fila que no se puede volver a leer lleva una raya', async () => {
    const { fixture, elemento } = await abrir(false, { ...ENTREGA, estado: 'RECHAZADO', errorDetalle: 'Hay 2 celdas con una fórmula' });
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/archivos/5/filas-observadas')
      .flush({
        archivoId: 5,
        nombre: 'entrega.zip',
        estado: 'RECHAZADO',
        motivoDelRechazo: 'Hay 2 celdas con una fórmula',
        total: 1,
        filas: [{ fila: 7, tipo: 'OBSERVADA', motivo: 'Fórmula en la columna 2; Fórmula en la columna 4', contenido: [] }],
      });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(elemento.querySelector('#titulo-filas-observadas')?.textContent).toBe('Filas para revisar');
    const celdas = [...elemento.querySelectorAll('section tbody td')].map((celda) => celda.textContent?.trim());
    expect(celdas).toEqual(['7', 'Observada', 'Fórmula en la columna 2; Fórmula en la columna 4', '—']);
  });

  it('AP-541 un archivo rechazado sin filas que señalar dice qué hacer', async () => {
    const { fixture, elemento } = await abrir(false, { ...ENTREGA, estado: 'RECHAZADO', errorDetalle: 'El Excel está cifrado' });
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/archivos/5/filas-observadas')
      .flush({ archivoId: 5, nombre: 'entrega.zip', estado: 'RECHAZADO', motivoDelRechazo: 'El Excel está cifrado', total: 0, filas: [] });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(elemento.querySelector('section')?.textContent).toContain('pida el archivo corregido');
  });
});
