import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfirmacionEnBloque } from './contrato';
import { EstadoDeCuentaApi } from './estado-de-cuenta-api';

/** Datos sintéticos. */
const HECHO = { confirmados: 2, omitidos: [], resumen: {} } as unknown as ConfirmacionEnBloque;

function confirmar(cruceIds?: readonly number[]) {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
  const respuestas: ConfirmacionEnBloque[] = [];
  TestBed.inject(EstadoDeCuentaApi)
    .confirmarExactos(7, cruceIds)
    .subscribe((respuesta) => respuestas.push(respuesta));
  const peticion = TestBed.inject(HttpTestingController).expectOne('/api/v1/cortes/7/estado-cuenta/confirmar-exactos');
  return { respuestas, peticion };
}

describe('EstadoDeCuentaApi', () => {
  it('CP-041-05-6 confirmar en bloque sin elegir envía solo la declaración: entran todas las que cuadran', () => {
    const { respuestas, peticion } = confirmar();

    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toEqual({ revisado: true });
    peticion.flush(HECHO);
    expect(respuestas).toEqual([HECHO]);
  });

  it('CP-041-05-6 confirmar en bloque las elegidas envía sus cruces con la declaración', () => {
    const { peticion } = confirmar([77, 79]);

    expect(peticion.request.body).toEqual({ revisado: true, cruceIds: [77, 79] });
  });
});
