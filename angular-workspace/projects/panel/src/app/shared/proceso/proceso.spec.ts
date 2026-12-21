import { TestBed } from '@angular/core/testing';
import { Proceso } from './proceso';

function proceso(entradas: { porcentaje?: number | null; barra?: boolean; fase?: string }) {
  const fixture = TestBed.createComponent(Proceso);
  fixture.componentRef.setInput('etiqueta', 'Corrida en curso');
  for (const [nombre, valor] of Object.entries(entradas)) {
    fixture.componentRef.setInput(nombre, valor);
  }
  fixture.detectChanges();
  const elemento = fixture.nativeElement as HTMLElement;
  return {
    fixture,
    barras: () => Array.from(elemento.querySelectorAll<HTMLElement>('[role="progressbar"]')),
    vivo: () => elemento.querySelector('[aria-live]'),
  };
}

describe('conc-proceso (UXC-35; N-03, AP-472)', () => {
  it('CP-RNF070-189 con el avance del servidor, una barra con su valor y su nombre; sin avance, sin porcentaje', () => {
    const conAvance = proceso({ porcentaje: 30 });
    expect(conAvance.barras()).toHaveLength(1);
    expect(conAvance.barras()[0].getAttribute('aria-valuenow')).toBe('30');
    expect(conAvance.barras()[0].getAttribute('aria-label')).toBe('Corrida en curso');

    TestBed.resetTestingModule();
    // La animada y la quieta, para quien pide menos movimiento: el CSS muestra solo una, ninguna con valor
    const sinAvance = proceso({});
    expect(sinAvance.barras()).toHaveLength(2);
    expect(sinAvance.barras().every((barra) => barra.getAttribute('aria-valuenow') === null)).toBe(true);
  });

  it('CP-RNF070-189 en cola, sin barra al 0 % (AP-391); sin fase, sin región viva (F23)', () => {
    const { barras, vivo } = proceso({ porcentaje: 0, barra: false });
    expect(barras()).toHaveLength(0);
    expect(vivo()).toBeNull();
  });

  it('CP-RNF070-190 con fase, anuncia por tramos de 25 % y no en cada cambio', () => {
    const { fixture, vivo } = proceso({ porcentaje: 10, fase: 'Subiendo reporte.xlsx' });
    expect(vivo()?.textContent).toBe('Subiendo reporte.xlsx: 0 %.');
    expect(vivo()?.getAttribute('role')).toBe('status');
    fixture.componentRef.setInput('porcentaje', 49);
    fixture.detectChanges();
    expect(vivo()?.textContent).toBe('Subiendo reporte.xlsx: 25 %.');
    fixture.componentRef.setInput('porcentaje', null);
    fixture.componentRef.setInput('fase', 'Validando reporte.xlsx en el servidor');
    fixture.detectChanges();
    expect(vivo()?.textContent).toBe('Validando reporte.xlsx en el servidor.');
  });
});
