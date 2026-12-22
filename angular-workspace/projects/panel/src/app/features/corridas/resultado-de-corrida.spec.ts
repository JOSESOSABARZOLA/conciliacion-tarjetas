import { TestBed } from '@angular/core/testing';
import { Corrida } from '../../core/api/contrato';
import { ResultadoDeCorrida } from './resultado-de-corrida';

const CORRIDA: Corrida = {
  id: 41,
  tipo: 'CONCILIACION',
  estado: 'COMPLETADA',
  packVersion: '0.12.0',
  gitCommit: 'abc1234',
  iniciadaAt: '2026-12-01T10:00:00Z',
  finalizadaAt: '2026-12-01T10:00:05Z',
  resultados: {
    conciliadas: 14,
    pendientesLegitimas: 0,
    erroresAbiertos: 4,
    sobrantes: 0,
    excluidos: 2,
    rechazadas: 1,
    propuestasDebiles: 0,
    esperandoBanco: 0,
    totalRegistros: 19,
    totalMonto: '9876.54',
    diferencia: { conteo: 0, monto: '0.00' },
    avisos: ['El reporte del ERP es anterior al fin del corte'],
    ecuacionOk: true,
  },
  montos: {
    conciliadas: '7000.00',
    pendientesLegitimas: '0.00',
    erroresAbiertos: '2500.00',
    sobrantes: '0.00',
    excluidos: '300.00',
    rechazadas: '76.54',
    propuestasDebiles: '0.00',
    esperandoBanco: '0.00',
  },
  pctCruce: '73.68',
  desglose: { comision: '123.45', iva: '18.52', renta: '2.00' },
  insumos: [{ archivoId: 3, nombre: 'liquidacion.xls', tipo: 'LIQUIDACION', hash: 'ab'.repeat(32), recibidoAt: '2026-12-01T09:00:00Z' }],
};

describe('ResultadoDeCorrida (HU-024)', () => {
  it('muestra cada término y los importes tal como los da el backend, sin calcular nada', async () => {
    await TestBed.configureTestingModule({ imports: [ResultadoDeCorrida] }).compileComponents();
    const fixture = TestBed.createComponent(ResultadoDeCorrida);
    fixture.componentRef.setInput('corrida', CORRIDA);
    await fixture.whenStable();
    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';

    expect(texto).toContain('La ecuación de control cuadra');
    for (const valor of ['19', '14', '4', '1', 'USD 9.876,54', 'USD 0,00', 'USD 123,45', 'USD 18,52', 'USD 2,00']) {
      expect(texto).toContain(valor);
    }
    expect(texto).toContain('El reporte del ERP es anterior al fin del corte');
    expect(texto).toContain('liquidacion.xls');
  });

  it('CP-RNF070-211 la ecuación va dentro de la sección de la corrida, sin otro marco encima (F34, AP-476)', async () => {
    await TestBed.configureTestingModule({ imports: [ResultadoDeCorrida] }).compileComponents();
    const fixture = TestBed.createComponent(ResultadoDeCorrida);
    fixture.componentRef.setInput('corrida', CORRIDA);
    await fixture.whenStable();
    const control = (fixture.nativeElement as HTMLElement).querySelector('conc-control') as HTMLElement;
    expect(control.classList).toContain('incrustado');
  });

  it('avisa cuando la ecuación no cuadra', async () => {
    await TestBed.configureTestingModule({ imports: [ResultadoDeCorrida] }).compileComponents();
    const fixture = TestBed.createComponent(ResultadoDeCorrida);
    const resultados = CORRIDA.resultados;
    if (!resultados) {
      throw new Error('falta el resultado de prueba');
    }
    fixture.componentRef.setInput('corrida', {
      ...CORRIDA,
      resultados: { ...resultados, ecuacionOk: false, diferencia: { conteo: 1, monto: '10.00' } },
    });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('La ecuación de control no cuadra');
  });
});
