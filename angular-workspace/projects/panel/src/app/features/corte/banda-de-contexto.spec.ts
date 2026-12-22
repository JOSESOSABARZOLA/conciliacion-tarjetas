import { TestBed } from '@angular/core/testing';
import { CorteDetalle } from '../../core/api/contrato';
import { CorteConocido } from '../../core/marco/cortes-conocidos';
import { BandaDeContexto } from './banda-de-contexto';

const CORTE = {
  corteId: 7,
  estado: 'ABIERTO',
  checklistCierre: { erroresAbiertos: 14, debilesPendientes: 0, sobrantesSinExportar: 0 },
  etapas: { preparada: true, bancoListo: false, liquidacionesPorDecidir: 3, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 0 },
  corridas: [],
  archivosRechazados: [],
} as unknown as CorteDetalle;

async function abrir(conocido: CorteConocido | undefined, corte: CorteDetalle | null) {
  const fixture = TestBed.createComponent(BandaDeContexto);
  fixture.componentRef.setInput('corteId', '7');
  fixture.componentRef.setInput('conocido', conocido);
  fixture.componentRef.setInput('corte', corte);
  await fixture.whenStable();
  return (fixture.nativeElement as HTMLElement).querySelector('[role="group"]') as HTMLElement;
}

describe('BandaDeContexto (UXC-37)', () => {
  it('CP-RNF070-246 dice el liquidador, el periodo, la etapa y el estado del corte, y no es un título (UXI-14)', async () => {
    const banda = await abrir({ liquidador: 'Liquidador A', valesDesde: '2026-11-12', valesHasta: '2026-11-16' }, CORTE);
    const texto = banda.textContent ?? '';
    expect(banda.getAttribute('aria-label')).toBe('Corte');
    expect(texto).toContain('Liquidador A');
    expect(texto).toContain('Corte del 12 al 16-nov-2026');
    expect(texto).toContain('Etapa 2 de 4');
    expect(banda.querySelector('conc-estado')?.textContent).toContain('Abierto');
    expect(banda.querySelector('h1, h2, h3')).toBeNull();
  });

  it('CP-RNF070-247 sin preparar, dice «Corte por preparar» (AP-444); si el corte no llega, su número', async () => {
    const sinPreparar = await abrir({ liquidador: 'Liquidador A', valesDesde: null, valesHasta: null }, null);
    expect(sinPreparar.textContent).toContain('Corte por preparar');
    const sinDatos = await abrir(undefined, null);
    expect(sinDatos.textContent?.trim()).toBe('Corte 7');
  });
});
