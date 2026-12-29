import { TestBed } from '@angular/core/testing';
import { estadoLegible } from './catalogo-de-estados';
import { EtiquetaDeEstado } from './etiqueta-de-estado';

describe('EtiquetaDeEstado (CUI-22)', () => {
  it('muestra el estado en español, con icono y con el papel que da su color', async () => {
    await TestBed.configureTestingModule({ imports: [EtiquetaDeEstado] }).compileComponents();
    const fixture = TestBed.createComponent(EtiquetaDeEstado);
    fixture.componentRef.setInput('dominio', 'voucher');
    fixture.componentRef.setInput('codigo', 'NO_CUADRADA');
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.textContent?.trim()).toBe('Con error');
    expect(elemento.querySelector('.estado--peligro')).not.toBeNull();
    expect(elemento.querySelector('conc-icono')?.getAttribute('aria-hidden')).toBe('true');
    // El código interno no va en `title` (UXA-13)
    expect(elemento.querySelector('.estado')?.hasAttribute('title')).toBe(false);
  });

  it('CP-RNF070-249 en una tabla usa la etiqueta corta del catálogo; fuera de ella, la completa (M05)', async () => {
    const fixture = TestBed.createComponent(EtiquetaDeEstado);
    fixture.componentRef.setInput('dominio', 'estado-cuenta');
    fixture.componentRef.setInput('codigo', 'PENDIENTE_LEGITIMO');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.textContent?.trim()).toBe('Pendiente legítimo: se paga el mes siguiente');

    fixture.componentRef.setInput('enTabla', true);
    await fixture.whenStable();
    expect(elemento.textContent?.trim()).toBe('Se paga el mes siguiente');

    // Sin etiqueta corta en el catálogo, la de siempre
    fixture.componentRef.setInput('codigo', 'SIN_ACREDITACION');
    await fixture.whenStable();
    expect(elemento.textContent?.trim()).toBe('Falta el pago');
  });

  it('el mismo código cambia de significado según el dominio, y un código desconocido se ve tal cual', () => {
    expect(estadoLegible('exportacion', 'FALLIDA').etiqueta).toBe('Rechazado por el ERP');
    expect(estadoLegible('corrida', 'FALLIDA').etiqueta).toBe('Falló');
    expect(estadoLegible('semaforo', 'ROJO')).toEqual({ etiqueta: 'Requiere atención', rol: 'peligro', icono: 'exclamacion' });
    expect(estadoLegible('archivo', 'NUEVO_ESTADO')).toEqual({ etiqueta: 'NUEVO_ESTADO', rol: 'neutro', icono: 'punto' });
  });

  it('CP-RNF070-316 el resultado que es el único de su grupo lleva el nombre y el color del grupo (F8)', () => {
    for (const [resultado, grupo] of [
      ['SIN_ACREDITACION', 'ROJO'],
      ['PENDIENTE_LEGITIMO', 'GRIS'],
    ]) {
      const fila = estadoLegible('estado-cuenta', resultado);
      const tarjeta = estadoLegible('semaforo-estado-cuenta', grupo);
      expect(fila.etiquetaCorta ?? fila.etiqueta).toBe(tarjeta.etiqueta);
      expect(fila.rol).toBe(tarjeta.rol);
    }
  });
});
