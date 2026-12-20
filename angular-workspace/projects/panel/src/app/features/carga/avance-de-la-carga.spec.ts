import { TestBed } from '@angular/core/testing';
import { AvanceDeLaCarga, FaseDeCarga } from './avance-de-la-carga';

const NOMBRE = 'reporte-erp-sintetico.xlsx';
/** 3,2 MB de 7,6 MB, en bytes. */
const CARGADOS = 3_355_443;
const TOTAL = 7_969_178;

function progreso(fase: FaseDeCarga, cargados = 0, total: number | null = null, espera?: string) {
  const fixture = TestBed.createComponent(AvanceDeLaCarga);
  fixture.componentRef.setInput('nombre', NOMBRE);
  fixture.componentRef.setInput('fase', fase);
  fixture.componentRef.setInput('cargados', cargados);
  fixture.componentRef.setInput('total', total);
  if (espera) {
    fixture.componentRef.setInput('espera', espera);
  }
  fixture.detectChanges();
  const elemento = fixture.nativeElement as HTMLElement;
  return {
    fixture,
    elemento,
    barras: () => Array.from(elemento.querySelectorAll<HTMLElement>('[role="progressbar"]')),
    anuncio: () => elemento.querySelector('[aria-live="polite"]')?.textContent?.trim(),
    texto: () => elemento.textContent?.replace(/\s+/g, ' ').trim(),
  };
}

describe('AvanceDeLaCarga, sobre conc-proceso', () => {
  it('CP-RNF070-57 al subir, la barra va determinada con el porcentaje, los MB en es-EC y su etiqueta', () => {
    const { barras, anuncio, texto } = progreso('subiendo', CARGADOS, TOTAL);
    expect(texto()).toContain('Subiendo… 42 %');
    expect(texto()).toContain('3,2 MB de 7,6 MB');
    const [barra] = barras();
    expect(barras()).toHaveLength(1);
    expect(barra.tagName.toLowerCase()).toBe('mat-progress-bar');
    expect(barra.getAttribute('aria-label')).toBe(`Avance de la carga de ${NOMBRE}`);
    expect(barra.getAttribute('aria-valuenow')).toBe('42');
    // El lector de pantalla oye el avance por tramos de 25 %, no cada evento
    expect(anuncio()).toBe(`Subiendo ${NOMBRE}: 25 %.`);
  });

  it('CP-RNF070-58 el anuncio cambia solo al pasar de tramo, y sin total la subida va sin porcentaje', () => {
    const { fixture, anuncio } = progreso('subiendo', 0, 1000);
    expect(anuncio()).toBe(`Subiendo ${NOMBRE}: 0 %.`);
    fixture.componentRef.setInput('cargados', 490);
    fixture.detectChanges();
    expect(anuncio()).toBe(`Subiendo ${NOMBRE}: 25 %.`);
    fixture.componentRef.setInput('cargados', 500);
    fixture.detectChanges();
    expect(anuncio()).toBe(`Subiendo ${NOMBRE}: 50 %.`);

    TestBed.resetTestingModule();
    const sinTotal = progreso('subiendo', 2048, null);
    expect(sinTotal.texto()).toContain('Subiendo…');
    expect(sinTotal.texto()).not.toContain('%');
    expect(sinTotal.texto()).toContain('2,0 kB');
    expect(sinTotal.barras().every((barra) => barra.getAttribute('aria-valuenow') === null)).toBe(true);
    expect(sinTotal.anuncio()).toBe(`Subiendo ${NOMBRE}.`);
  });

  it('CP-RNF070-59 al validar, la barra va sin porcentaje ni tiempo y dice qué pasa y qué se pide', () => {
    const { barras, anuncio, texto } = progreso(
      'validando',
      0,
      null,
      'Con el reporte del ERP puede tardar más de un minuto. No cierre esta pantalla.',
    );
    expect(texto()).toContain('Validando el archivo en el servidor…');
    expect(texto()).toContain('Con el reporte del ERP puede tardar más de un minuto. No cierre esta pantalla.');
    expect(texto()).not.toContain('%');
    // La animada y la quieta, para quien pide menos movimiento: el CSS muestra solo una, ninguna con valor
    expect(barras().map((barra) => barra.getAttribute('aria-label'))).toEqual([
      `Avance de la carga de ${NOMBRE}`,
      `Avance de la carga de ${NOMBRE}`,
    ]);
    expect(barras().every((barra) => barra.getAttribute('aria-valuenow') === null)).toBe(true);
    expect(anuncio()).toBe(`Validando ${NOMBRE} en el servidor.`);
  });
});
