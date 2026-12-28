import { HttpHeaders, HttpResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { diagnosticoDe } from '../http/problema';
import { DescargaArchivoService, nombreDelArchivo } from './descarga-archivo';

const conCabecera = (valor: string) => new HttpResponse({ headers: new HttpHeaders({ 'Content-Disposition': valor }) });

describe('DescargaArchivoService (UXA-21, UXT-09)', () => {
  it('CP-RNF070-79 toma el nombre de Content-Disposition, prefiere filename* y nunca deja una ruta', () => {
    expect(nombreDelArchivo(conCabecera('attachment; filename="libro-de-cuadre.xlsx"'))).toBe('libro-de-cuadre.xlsx');
    expect(nombreDelArchivo(conCabecera("attachment; filename=\"x.xlsx\"; filename*=UTF-8''conciliaci%C3%B3n.xlsx"))).toBe(
      'conciliación.xlsx',
    );
    expect(nombreDelArchivo(conCabecera('attachment; filename="../../etc/passwd"'))).toBe('passwd');
    expect(nombreDelArchivo(new HttpResponse({}))).toBeNull();
  });

  it('CP-RNF070-79 descarga los bytes del servidor con su nombre y libera el enlace temporal', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const crear = vi.fn().mockReturnValue('blob:prueba');
    const liberar = vi.fn();
    Object.assign(URL, { createObjectURL: crear, revokeObjectURL: liberar });
    const clic = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const descarga = TestBed.inject(DescargaArchivoService).descargar('/api/v1/cortes/7/reporte-banco.xlsx', 'reporte.xlsx');

    const peticion = TestBed.inject(HttpTestingController).expectOne('/api/v1/cortes/7/reporte-banco.xlsx');
    expect(peticion.request.responseType).toBe('blob');
    const contenido = new Blob(['bytes del servidor']);
    peticion.flush(contenido, { headers: { 'Content-Disposition': 'attachment; filename="reporte-banco-7.xlsx"' } });
    await descarga;

    expect(crear).toHaveBeenCalledWith(contenido);
    const enlace = clic.mock.contexts[0] as HTMLAnchorElement;
    expect(enlace.download).toBe('reporte-banco-7.xlsx');
    expect(liberar).toHaveBeenCalledWith('blob:prueba');
    expect(document.querySelector('a[download]')).toBeNull();
    clic.mockRestore();
  });

  it('CP-RNF070-79 si el servidor responde con un error, lo lanza para que la pantalla lo explique', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const descarga = TestBed.inject(DescargaArchivoService).descargar('/api/v1/exportaciones/3/archivo', 'archivo.txt');
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/exportaciones/3/archivo')
      .flush(new Blob(['{}']), { status: 409, statusText: 'Conflicto' });

    await expect(descarga).rejects.toMatchObject({ status: 409 });
  });

  it('CP-RNF070-287 el motivo del servidor llega aunque el error venga como bytes (N15)', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const descarga = TestBed.inject(DescargaArchivoService).descargar('/api/v1/cortes/7/asiento-cobro.xlsx', 'asiento.xlsx');
    const motivo = { codigo: 'BANCO_PENDIENTE', quePaso: 'El corte no tiene pagos confirmados' };
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/cortes/7/asiento-cobro.xlsx')
      .flush(new Blob([JSON.stringify(motivo)]), { status: 409, statusText: 'Conflicto' });

    const error: unknown = await descarga.catch((fallo: unknown) => fallo);
    expect(diagnosticoDe(error).quePaso).toBe('El corte no tiene pagos confirmados');
    expect(diagnosticoDe(error).detalles).toContain('Código BANCO_PENDIENTE');
  });
});
