import { CorteDetalle } from '../../core/api/contrato';
import { estadosDeLasEtapas, pasoActual } from './etapas-del-corte';

function datos(
  preparada: boolean,
  bancoListo: boolean,
  conciliada: boolean,
  estado: CorteDetalle['estado'] = 'ABIERTO',
  liquidacionesPorDecidir = 0,
): Pick<CorteDetalle, 'estado' | 'etapas'> {
  return {
    estado,
    etapas: { preparada, bancoListo, conciliada, liquidacionesPorDecidir, liquidacionesPorRevisar: 0, valesEsperandoBanco: 0 },
  };
}

describe('Etapas del corte (AP-325)', () => {
  // [preparada, bancoListo, conciliada] → estados y paso actual con el corte abierto: la actual es la primera no lista
  it.each([
    [false, false, false, ['en-curso', 'bloqueado', 'bloqueado', 'bloqueado'], 1],
    [false, false, true, ['en-curso', 'bloqueado', 'bloqueado', 'bloqueado'], 1],
    [false, true, false, ['en-curso', 'bloqueado', 'bloqueado', 'bloqueado'], 1],
    [false, true, true, ['en-curso', 'bloqueado', 'bloqueado', 'bloqueado'], 1],
    [true, false, false, ['hecho', 'en-curso', 'bloqueado', 'bloqueado'], 2],
    [true, false, true, ['hecho', 'en-curso', 'bloqueado', 'bloqueado'], 2],
    [true, true, false, ['hecho', 'hecho', 'en-curso', 'bloqueado'], 3],
    [true, true, true, ['hecho', 'hecho', 'hecho', 'en-curso'], 4],
  ])(
    'CP-019-01-14 abierto, preparada %s, banco listo %s y conciliada %s: %j, paso actual %i',
    (preparada, bancoListo, conciliada, estados, numero) => {
      const corte = datos(preparada, bancoListo, conciliada);

      expect(estadosDeLasEtapas(corte)).toEqual(estados);
      expect(pasoActual(corte)?.numero).toBe(numero);
      expect(estadosDeLasEtapas(corte).filter((estado) => estado === 'en-curso')).toHaveLength(1);
    },
  );

  it.each([
    [false, false, false],
    [false, false, true],
    [false, true, false],
    [false, true, true],
    [true, false, false],
    [true, false, true],
    [true, true, false],
    [true, true, true],
  ])('CP-019-01-15 cerrado, preparada %s, banco listo %s y conciliada %s: todas listas y sin paso actual', (preparada, bancoListo, conciliada) => {
    const corte = datos(preparada, bancoListo, conciliada, 'CERRADO');

    expect(estadosDeLasEtapas(corte)).toEqual(['hecho', 'hecho', 'hecho', 'hecho']);
    expect(pasoActual(corte)).toBeNull();
  });

  it('CP-019-01-16 el paso actual dice qué hace, con su acción, y en la etapa 2 cuántas liquidaciones faltan por decidir', () => {
    expect(pasoActual(datos(false, false, false))).toMatchObject({
      numero: 1,
      tituloDelPaso: 'Preparar el corte',
      accion: 'PREPARAR',
    });
    expect(pasoActual(datos(false, false, false))?.explicacion).toContain('No contabiliza nada.');
    expect(pasoActual(datos(true, false, false, 'ABIERTO', 3))).toMatchObject({
      accion: 'ESTADO_DE_CUENTA',
      explicacion: 'Faltan por decidir 3 liquidaciones frente al estado de cuenta.',
    });
    expect(pasoActual(datos(true, false, false, 'ABIERTO', 1))?.explicacion).toBe(
      'Falta por decidir 1 liquidación frente al estado de cuenta.',
    );
    expect(pasoActual(datos(true, false, false, 'ABIERTO', 0))).toMatchObject({
      numero: 2,
      accion: 'ESTADO_DE_CUENTA',
      explicacion: 'Falta cargar el estado de cuenta: ninguno trae créditos en las fechas del corte.',
    });
    expect(pasoActual(datos(true, true, false))?.accion).toBe('CONCILIAR');
    expect(pasoActual(datos(true, true, true))).toMatchObject({ accion: 'LO_QUE_FALTA', tituloDelPaso: 'Cerrar el corte' });
  });

  it('CP-019-01-17 un corte conciliado con el banco, sin cerrar, sigue el estado de sus etapas', () => {
    expect(estadosDeLasEtapas(datos(true, true, false, 'CONCILIADO_BANCO'))).toEqual([
      'hecho',
      'hecho',
      'en-curso',
      'bloqueado',
    ]);
  });
});
