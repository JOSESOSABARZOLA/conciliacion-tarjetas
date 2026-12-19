import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ArchivosRechazados } from './archivos-rechazados';

describe('ArchivosRechazados (AP-407; UXA-24)', () => {
  it('CP-RNF070-72 avisa como alerta de cada archivo con su motivo, y dice qué hacer con el enlace a Archivos recibidos', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(ArchivosRechazados);
    fixture.componentRef.setInput('titulo', 'La entrega se recibió, pero 2 archivos se rechazaron');
    fixture.componentRef.setInput('archivos', [
      { id: 11, nombre: 'liquidacion-a.xls', motivo: 'El total del bloque no cuadra.' },
      { id: 12, nombre: 'liquidacion-b.xls', motivo: 'Falta la hoja del detalle.' },
    ]);
    await fixture.whenStable();
    const alerta = (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]');
    const filas = Array.from(alerta?.querySelectorAll('li') ?? []);

    expect(alerta?.querySelector('.titulo')?.textContent?.trim()).toBe(
      'La entrega se recibió, pero 2 archivos se rechazaron',
    );
    expect(filas.length).toBe(2);
    expect(filas[0].querySelector('.mono')?.textContent).toBe('liquidacion-a.xls');
    expect(filas[0].querySelector('.motivo')?.textContent).toBe('El total del bloque no cuadra.');
    expect(filas[1].textContent).toContain('(archivo 12)');
    const enlace = alerta?.querySelector('a');
    expect(enlace?.textContent).toBe('Archivos recibidos');
    expect(enlace?.getAttribute('href')).toBe('/ingesta');
  });
});
