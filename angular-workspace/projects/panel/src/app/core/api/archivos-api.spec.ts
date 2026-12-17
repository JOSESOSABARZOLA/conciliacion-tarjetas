import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ArchivosApi, AvanceDeCarga } from './archivos-api';
import { ArchivoCargado } from './contrato';

/** Datos sintéticos. */
const VALIDADO: ArchivoCargado = { id: 9, estado: 'VALIDADO', totalRegistros: 120, totalMonto: '1520.30', rechazados: [] };

function subirConAvance(bancoId: number | null) {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
  const avances: AvanceDeCarga[] = [];
  const archivo = new File(['x'.repeat(1000)], 'liquidacion-sintetica.zip');
  TestBed.inject(ArchivosApi)
    .cargarConAvance(archivo, 'LIQUIDACION', bancoId)
    .subscribe((avance) => avances.push(avance));
  const peticion = TestBed.inject(HttpTestingController).expectOne('/api/v1/archivos');
  return { avances, peticion };
}

describe('ArchivosApi', () => {
  it('CP-RNF070-55 informa la subida al 0, 50 y 100 %, pasa una sola vez a «validando» y termina con el resultado', () => {
    const { avances, peticion } = subirConAvance(1);
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.reportUploadProgress).toBe(true);
    const datos = peticion.request.body as FormData;
    expect(datos.get('tipo')).toBe('LIQUIDACION');
    expect(datos.get('bancoId')).toBe('1');

    peticion.event({ type: HttpEventType.UploadProgress, loaded: 0, total: 1200 });
    peticion.event({ type: HttpEventType.UploadProgress, loaded: 600, total: 1200 });
    peticion.event({ type: HttpEventType.UploadProgress, loaded: 1200, total: 1200 });
    peticion.event({ type: HttpEventType.UploadProgress, loaded: 1200, total: 1200 });
    peticion.flush(VALIDADO, { status: 201, statusText: 'Created' });

    expect(avances).toEqual([
      // Al enviarse, desde 0 con el tamaño del archivo; después, con lo que informa el navegador
      { fase: 'subiendo', cargados: 0, total: 1000 },
      { fase: 'subiendo', cargados: 0, total: 1200 },
      { fase: 'subiendo', cargados: 600, total: 1200 },
      { fase: 'validando' },
      { fase: 'listo', resultado: VALIDADO },
    ]);
  });

  it('CP-RNF070-56 sin el total de la subida, el avance va sin porcentaje; sin liquidador, no se envía', () => {
    const { avances, peticion } = subirConAvance(null);
    expect((peticion.request.body as FormData).has('bancoId')).toBe(false);

    peticion.event({ type: HttpEventType.UploadProgress, loaded: 400 });
    peticion.flush({ estado: 'DUPLICADO', archivoOriginalId: 3, cargadoAt: '2026-12-01T10:00:00-05:00' });

    expect(avances).toEqual([
      { fase: 'subiendo', cargados: 0, total: 1000 },
      { fase: 'subiendo', cargados: 400, total: null },
      { fase: 'listo', resultado: { estado: 'DUPLICADO', archivoOriginalId: 3, cargadoAt: '2026-12-01T10:00:00-05:00' } },
    ]);
  });
});
