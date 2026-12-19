import { TestBed } from '@angular/core/testing';
import { AvisoProvisional } from './aviso-provisional';

describe('AvisoProvisional (DEC-059; UXA-24)', () => {
  it('CP-RNF070-73 dice que los datos son sintéticos y los formatos provisionales, como nota y no como alerta', async () => {
    const fixture = TestBed.createComponent(AvisoProvisional);
    await fixture.whenStable();
    const nota = (fixture.nativeElement as HTMLElement).querySelector('[role="note"]');

    expect(nota?.textContent?.trim()).toBe(
      'Datos sintéticos y formatos provisionales: las cifras y los archivos de este panel no son definitivos.',
    );
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')).toBeNull();
  });
});
