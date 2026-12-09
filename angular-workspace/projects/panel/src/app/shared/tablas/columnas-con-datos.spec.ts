import { columnasConDatos } from './columnas-con-datos';

describe('columnasConDatos (iteración 2, plan 1.11)', () => {
  it('CP-RNF070-43 solo quedan las columnas con algún dato; null, vacío y false no cuentan', () => {
    const filas = [
      { marca: null, documento: '', depurado: undefined, acciones: false },
      { marca: 'VISA', documento: null, depurado: undefined, acciones: false },
    ];

    const columnas = columnasConDatos(filas, {
      marca: (fila) => fila.marca,
      documento: (fila) => fila.documento,
      depurado: (fila) => fila.depurado,
      acciones: (fila) => fila.acciones,
    });

    expect([...columnas]).toEqual(['marca']);
    expect(columnasConDatos([], { marca: () => 'VISA' }).size).toBe(0);
  });
});
