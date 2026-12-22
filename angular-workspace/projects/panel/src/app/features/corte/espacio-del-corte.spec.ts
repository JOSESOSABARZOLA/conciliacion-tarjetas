import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding, withRouterConfig } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { CorteDetalle } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { CorteActual } from './corte-actual';
import { EspacioDelCorte } from './espacio-del-corte';

@Component({ template: '<h1>Pestaña</h1>' })
class Pestana {}

const CORTE = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-11',
  fechaHasta: '2026-11-17',
  valesDesde: '2026-11-12',
  valesHasta: '2026-11-16',
  estado: 'ABIERTO',
  checklistCierre: { erroresAbiertos: 14, debilesPendientes: 0, sobrantesSinExportar: 0 },
  etapas: { preparada: true, bancoListo: false, liquidacionesPorDecidir: 3, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 0 },
  corridas: [],
  archivosRechazados: [],
} as unknown as CorteDetalle;

async function abrir(rol: string, url = '/cortes/7/errores', corte: CorteDetalle = CORTE) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter(
        [
          {
            path: 'cortes/:corteId',
            component: EspacioDelCorte,
            providers: [CorteActual],
            children: [
              { path: '', component: Pestana },
              { path: 'errores', component: Pestana },
              { path: 'erp', component: Pestana },
            ],
          },
        ],
        withComponentInputBinding(),
        withRouterConfig({ paramsInheritanceStrategy: 'always' }),
      ),
      { provide: Sesion, useValue: { tieneRol: (roles: readonly string[]) => roles.includes(rol), usuario: () => null } },
    ],
  });
  const harness = await RouterTestingHarness.create();
  await harness.navigateByUrl(url);
  const http = TestBed.inject(HttpTestingController);
  for (const peticion of http.match('/api/v1/cortes/7')) {
    peticion.flush(corte);
  }
  http.match('/api/v1/bancos').forEach((peticion) => peticion.flush([{ id: 1, nombre: 'Liquidador A', marcas: [] }]));
  await harness.fixture.whenStable();
  harness.detectChanges();
  return { harness, http, elemento: harness.routeNativeElement?.closest('div') ?? (harness.fixture.nativeElement as HTMLElement) };
}

function pestanas(elemento: HTMLElement): string[] {
  return Array.from(elemento.querySelectorAll('nav[aria-label="Pantallas del corte"] a')).map((a) => a.textContent?.replace(/\s+/g, ' ').trim() ?? '');
}

describe('EspacioDelCorte (UXS-06; NAV-1, NAV-2)', () => {
  it('CP-RNF070-105 las pestañas del corte llevan los contadores del servidor, dichos también al lector de pantalla', async () => {
    const { harness } = await abrir('ANALISTA');
    const elemento = harness.fixture.nativeElement as HTMLElement;

    expect(pestanas(elemento)).toEqual([
      'General',
      'Estado de cuenta , 3 liquidaciones por decidir',
      // Sin conciliar, un cero en cruces aún no se sabe: sin contador (F3 de la crítica 2)
      'Cruces',
      'Errores , 14 abiertos',
      'Sobrantes',
      'Vales',
      'Archivo para el ERP',
      'Exportables',
    ]);
    const errores = Array.from(elemento.querySelectorAll('nav a')).find((a) => a.textContent?.includes('Errores')) as HTMLElement;
    expect(errores.getAttribute('href')).toBe('/cortes/7/errores');
    expect(errores.querySelector('.contador--peligro')?.textContent).toBe('14');
    expect(elemento.querySelector('.contexto-del-corte')?.textContent).toContain('Etapa 2 de 4');
  });

  it('CP-RNF070-166 cada contador lleva el papel de lo que cuenta, según el catálogo de estados: decidir en advertencia, errores en peligro y cero en neutro (F12, AP-454)', async () => {
    const conciliado = { ...CORTE, etapas: { ...CORTE.etapas, conciliada: true } } as CorteDetalle;
    const { harness } = await abrir('ANALISTA', '/cortes/7/errores', conciliado);
    const elemento = harness.fixture.nativeElement as HTMLElement;
    const contador = (texto: string) =>
      Array.from(elemento.querySelectorAll('nav a'))
        .find((a) => a.textContent?.includes(texto))
        ?.querySelector('.contador')?.className;

    expect(contador('Estado de cuenta')).toBe('contador contador--advertencia');
    expect(contador('Cruces')).toBe('contador');
    expect(contador('Errores')).toBe('contador contador--peligro');
  });

  it('CP-RNF070-169 sin contador hasta que la etapa que lo produce esté hecha: un cero antes de saberse no parece «nada pendiente» (F3 de la crítica 2)', async () => {
    const sinPreparar = {
      ...CORTE,
      checklistCierre: { erroresAbiertos: 0, debilesPendientes: 0, sobrantesSinExportar: 0 },
      etapas: { ...CORTE.etapas, preparada: false, liquidacionesPorDecidir: 0 },
    } as CorteDetalle;
    const { harness } = await abrir('ANALISTA', '/cortes/7/errores', sinPreparar);
    expect(pestanas(harness.fixture.nativeElement as HTMLElement).slice(1, 4)).toEqual(['Estado de cuenta', 'Cruces', 'Errores']);

    TestBed.resetTestingModule();
    const conciliado = {
      ...sinPreparar,
      etapas: { ...sinPreparar.etapas, preparada: true, conciliada: true },
    } as CorteDetalle;
    const despues = await abrir('ANALISTA', '/cortes/7/errores', conciliado);
    expect(pestanas(despues.harness.fixture.nativeElement as HTMLElement).slice(1, 4)).toEqual([
      'Estado de cuenta , 0 liquidaciones por decidir',
      'Cruces , 0 por confirmar',
      'Errores , 0 abiertos',
    ]);
  });

  it('CP-RNF070-170 las liquidaciones por revisar van en su propio indicador, sin sumarse a las por decidir (F1 de la crítica 2)', async () => {
    const conAmbas = { ...CORTE, etapas: { ...CORTE.etapas, liquidacionesPorRevisar: 1 } } as CorteDetalle;
    const { harness } = await abrir('ANALISTA', '/cortes/7/errores', conAmbas);
    expect(pestanas(harness.fixture.nativeElement as HTMLElement)[1]).toBe(
      'Estado de cuenta , 3 liquidaciones por decidir, 1 por revisar',
    );

    TestBed.resetTestingModule();
    const soloPorRevisar = {
      ...CORTE,
      etapas: { ...CORTE.etapas, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 2 },
    } as CorteDetalle;
    const solo = await abrir('ANALISTA', '/cortes/7/errores', soloPorRevisar);
    const elemento = solo.harness.fixture.nativeElement as HTMLElement;
    expect(pestanas(elemento)[1]).toBe('Estado de cuenta , 2 por revisar');
    const indicador = Array.from(elemento.querySelectorAll('nav a'))
      .find((a) => a.textContent?.includes('Estado de cuenta'))
      ?.querySelector('.contador');
    expect(indicador?.className).toBe('contador contador--advertencia');
  });

  it('CP-RNF070-175 en «General» el encabezado del corte va antes de las pestañas: su título es lo primero que se lee (F23 de la crítica 2)', async () => {
    const { harness } = await abrir('ANALISTA', '/cortes/7');
    const elemento = harness.fixture.nativeElement as HTMLElement;
    const titulo = elemento.querySelector('h1') as HTMLElement;
    const pestanas = elemento.querySelector('nav[aria-label="Pantallas del corte"]') as HTMLElement;

    expect(titulo.textContent?.trim()).toBe('Liquidador A');
    expect(titulo.compareDocumentPosition(pestanas) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    const encabezado = elemento.querySelector('conc-encabezado') as HTMLElement;
    expect(encabezado.querySelector('.contexto')?.textContent).toContain('Corte del');
    expect(encabezado.querySelector('conc-estado')).not.toBeNull();
    // Sin acciones: la de la etapa va en el paso actual y las descargas, en «Salidas del corte»
    expect(encabezado.querySelectorAll('a, button')).toHaveLength(0);
  });

  it('CP-RNF070-178 los sobrantes del corte son una pestaña de su espacio, con los que faltan por exportar al conciliar (F16 de la crítica 2)', async () => {
    const conciliado = {
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, sobrantesSinExportar: 2 },
      etapas: { ...CORTE.etapas, conciliada: true },
    } as CorteDetalle;
    const { harness } = await abrir('ANALISTA', '/cortes/7/errores', conciliado);
    const elemento = harness.fixture.nativeElement as HTMLElement;
    const sobrantes = Array.from(elemento.querySelectorAll('nav a')).find((a) => a.textContent?.includes('Sobrantes')) as HTMLElement;

    expect(sobrantes.getAttribute('href')).toBe('/cortes/7/sobrantes');
    expect(sobrantes.textContent?.replace(/\s+/g, ' ').trim()).toBe('Sobrantes , 2 sin exportar');
    expect(sobrantes.querySelector('.contador')?.className).toBe('contador contador--advertencia');
  });

  it('CP-RNF070-153 en «General» no se repite la línea del corte: su título y la franja ya lo dicen; en las demás pestañas, sí (F9, AP-454)', async () => {
    const { harness } = await abrir('ANALISTA', '/cortes/7');
    const elemento = harness.fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('.contexto-del-corte')).toBeNull();

    await harness.navigateByUrl('/cortes/7/errores');
    harness.detectChanges();
    expect(elemento.querySelector('.contexto-del-corte')?.textContent).toContain('Etapa 2 de 4');
  });

  it('CP-RNF070-105 el auditor ve la pestaña del ERP; un rol que no opera ni audita, no (AP-417, AP-425)', async () => {
    const auditor = await abrir('AUDITOR');
    expect(pestanas(auditor.harness.fixture.nativeElement as HTMLElement)).toContain('Archivo para el ERP');

    TestBed.resetTestingModule();
    const otro = await abrir('INVITADO');
    expect(pestanas(otro.harness.fixture.nativeElement as HTMLElement)).not.toContain('Archivo para el ERP');
  });

  it('CP-RNF070-105 al cambiar de pestaña, el corte se vuelve a pedir para que los contadores digan lo de ahora', async () => {
    const { harness, http } = await abrir('ANALISTA');
    await harness.navigateByUrl('/cortes/7/erp');
    expect(http.match('/api/v1/cortes/7').length).toBe(1);
  });

  it('CP-RNF070-105 las pestañas son enlaces de navegación en una lista: la abierta lleva aria-current (AP-459)', async () => {
    const { harness } = await abrir('ANALISTA');
    const elemento = harness.fixture.nativeElement as HTMLElement;
    const lista = elemento.querySelector('nav[aria-label="Pantallas del corte"]') as HTMLElement;
    expect(lista.querySelector('[role="tablist"], [role="tab"]')).toBeNull();
    expect(lista.querySelectorAll('ul > li > a')).toHaveLength(8);
    const elegida = lista.querySelector('a[aria-current="page"]') as HTMLElement;
    expect(elegida.textContent).toContain('Errores');
    expect(elegida.classList).toContain('elegida');
  });
});

