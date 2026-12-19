import { convertToParamMap } from '@angular/router';
import { escribirLista, EsquemaDeLista, leerLista } from './estado-de-lista';

const ESQUEMA = {
  estados: { tipo: 'varias', parametro: 'estado', opciones: ['ABIERTO', 'EN_INVESTIGACION', 'DESCARTADO'] },
  orden: { tipo: 'opcion', parametro: 'sort', opciones: ['fecha,desc', 'valor,desc'] },
  tamano: { tipo: 'numero', parametro: 'size', opciones: [50, 100, 200] },
  pagina: { tipo: 'pagina', parametro: 'page' },
  texto: { tipo: 'texto', parametro: 'q', largo: 10 },
  codigo: { tipo: 'patron', parametro: 'codigo', patron: /^[A-Z]{2,5}$/ },
} as const satisfies EsquemaDeLista;

describe('Estado de lista en la dirección (UXT-03, UXD-24)', () => {
  it('CP-RNF070-78 sin parámetros, cada campo toma su valor por omisión, y al escribirlo la dirección queda limpia', () => {
    const estado = leerLista(convertToParamMap({}), ESQUEMA);

    expect(estado).toEqual({ estados: [], orden: 'fecha,desc', tamano: 50, pagina: 0, texto: '', codigo: null });
    expect(escribirLista(estado, ESQUEMA)).toEqual({ estado: null, sort: null, size: null, page: null, q: null, codigo: null });
  });

  it('CP-RNF070-78 lee los valores válidos y los vuelve a escribir igual', () => {
    const consulta = convertToParamMap({
      estado: 'DESCARTADO,ABIERTO',
      sort: 'valor,desc',
      size: '200',
      page: '3',
      q: '  lote 12  ',
      codigo: 'DIN',
    });
    const estado = leerLista(consulta, ESQUEMA);

    // Las opciones vuelven en el orden de la lista, no en el de la dirección
    expect(estado).toEqual({ estados: ['ABIERTO', 'DESCARTADO'], orden: 'valor,desc', tamano: 200, pagina: 3, texto: 'lote 12', codigo: 'DIN' });
    expect(escribirLista(estado, ESQUEMA)).toEqual({
      estado: 'ABIERTO,DESCARTADO',
      sort: 'valor,desc',
      size: 200,
      page: 3,
      q: 'lote 12',
      codigo: 'DIN',
    });
  });

  it('CP-RNF070-78 la dirección es un dato no confiable: lo que no se reconoce se ignora (DEC-014)', () => {
    const consulta = convertToParamMap({
      estado: 'ABIERTO,<script>',
      sort: 'drop table',
      size: '5000',
      page: '-1',
      q: 'x'.repeat(50),
      codigo: 'din; rm',
    });

    expect(leerLista(consulta, ESQUEMA)).toEqual({
      estados: ['ABIERTO'],
      orden: 'fecha,desc',
      tamano: 50,
      pagina: 0,
      texto: 'x'.repeat(10),
      codigo: null,
    });
    expect(leerLista(convertToParamMap({ page: '1234567' }), ESQUEMA).pagina).toBe(0);
  });
});
