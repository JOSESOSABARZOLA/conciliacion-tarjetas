import { TestBed } from '@angular/core/testing';
import { Diagnostico, TarjetaDeDiagnostico } from './diagnostico';

const COMPLETO: Diagnostico = {
  quePaso: 'El archivo no tiene las columnas esperadas',
  porQue: 'Falta la columna «Valor».',
  queHacer: 'Descargue el reporte otra vez desde el portal y vuelva a cargarlo.',
  detalles: ['Estado HTTP 422', 'Código ARCHIVO_INVALIDO'],
};

describe('TarjetaDeDiagnostico (CUI-11; UXA-24)', () => {
  it('CP-RNF070-71 explica qué pasó, por qué y qué hacer, como alerta, con lo técnico plegado', async () => {
    const fixture = TestBed.createComponent(TarjetaDeDiagnostico);
    fixture.componentRef.setInput('diagnostico', COMPLETO);
    await fixture.whenStable();
    const alerta = (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]');
    const parrafos = Array.from(alerta?.querySelectorAll('p') ?? []).map((p) => p.textContent?.trim());

    expect(alerta?.querySelector('h2')?.textContent?.trim()).toBe('El archivo no tiene las columnas esperadas');
    expect(parrafos).toEqual([
      'Por qué: Falta la columna «Valor».',
      'Qué hacer: Descargue el reporte otra vez desde el portal y vuelva a cargarlo.',
    ]);
    const detalles = alerta?.querySelector('details');
    expect(detalles?.open).toBe(false);
    expect(detalles?.querySelector('summary')?.textContent).toBe('Detalle para soporte');
    expect(detalles?.querySelector('button')?.textContent?.trim()).toBe('Copiar el detalle');
    expect(Array.from(detalles?.querySelectorAll('li') ?? []).map((li) => li.textContent)).toEqual(COMPLETO.detalles);
    // Sin `reintentable`, no ofrece reintentar
    expect(alerta?.querySelector(':scope > button')).toBeNull();
  });

  it('CP-RNF070-71 sin por qué, qué hacer ni detalles, solo lo que pasó', async () => {
    const fixture = TestBed.createComponent(TarjetaDeDiagnostico);
    fixture.componentRef.setInput('diagnostico', { quePaso: 'No hay conexión con el servidor.', porQue: null, queHacer: null, detalles: [] });
    await fixture.whenStable();
    const alerta = (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]');

    expect(alerta?.querySelectorAll('p').length).toBe(0);
    expect(alerta?.querySelector('details')).toBeNull();
  });

  it('CP-RNF070-71 con reintentable, «Volver a intentar» avisa a la pantalla', async () => {
    const fixture = TestBed.createComponent(TarjetaDeDiagnostico);
    fixture.componentRef.setInput('diagnostico', COMPLETO);
    fixture.componentRef.setInput('reintentable', true);
    let reintentos = 0;
    fixture.componentInstance.reintentar.subscribe(() => reintentos++);
    await fixture.whenStable();
    const boton = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.diagnostico > button');

    expect(boton?.textContent?.trim()).toBe('Volver a intentar');
    boton?.click();
    expect(reintentos).toBe(1);
  });
});
