import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CorteDeBanco, Progreso } from '../../core/api/contrato';
import { ProgresoService } from '../../core/progreso/progreso';
import { Sesion } from '../../core/sesion/sesion';
import { Corridas } from './corridas';

/** Datos sintéticos. */
const CORTE_7: CorteDeBanco = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-11',
  fechaHasta: '2026-11-17',
  valesDesde: '2026-11-12',
  valesHasta: '2026-11-16',
  estado: 'ABIERTO',
  insumosPorConciliar: 0,
  ultimaCorridaId: null,
  ultimaCorridaEstado: null,
};

async function cortesCon(para: string | undefined, cortes: CorteDeBanco[], operan = true) {
  return (await abrirCortes(para, cortes, operan)).elemento;
}

async function abrirCortes(para: string | undefined, cortes: CorteDeBanco[], operan = true) {
  await TestBed.configureTestingModule({
    imports: [Corridas],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { tieneRol: () => operan } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Corridas);
  fixture.componentRef.setInput('para', para);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([
    { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
  ]);
  await fixture.whenStable();
  http.expectOne('/api/v1/cortes?bancoId=1').flush(cortes);
  await fixture.whenStable();
  await fixture.whenStable();
  fixture.detectChanges();
  const estable = async (): Promise<void> => {
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    fixture.detectChanges();
  };
  return { elemento: fixture.nativeElement as HTMLElement, http, estable };
}

function aviso(elemento: HTMLElement): string | undefined {
  return elemento.querySelector('[role="status"] .nota')?.textContent?.replace(/\s+/g, ' ').trim();
}

function periodo(elemento: HTMLElement): HTMLAnchorElement {
  return elemento.querySelector('tbody a.periodo') as HTMLAnchorElement;
}

describe('Corridas', () => {
  it('CP-RNF070-51 pedida una pantalla del menú sin corte, avisa que falta el corte y su periodo abre esa pantalla', async () => {
    const elemento = await cortesCon('estado-cuenta', [CORTE_7]);
    expect(aviso(elemento)).toBe('Para ver el estado de cuenta, elija primero un corte: pulse su periodo en la tabla.');
    expect(periodo(elemento).getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(periodo(elemento).textContent).toContain(': ver el estado de cuenta');
  });

  it('CP-RNF070-52 sin cortes, el aviso dice que se cargue la liquidación y lleva a la carga; al auditor, sin enlace', async () => {
    const analista = await cortesCon('cruces-propuestos', []);
    expect(aviso(analista)).toBe(
      'Todavía no hay cortes de Diners Club. Para ver los cruces por confirmar, cargue primero la liquidación en Carga de archivos: con ella se crea el corte.',
    );
    expect(analista.querySelector('.nota a')?.getAttribute('href')).toBe('/carga');

    TestBed.resetTestingModule();
    const auditor = await cortesCon('errores', [], false);
    expect(aviso(auditor)).toBe(
      'Todavía no hay cortes de Diners Club. Para ver los errores, primero hay que cargar la liquidación: con ella se crea el corte.',
    );
    expect(auditor.querySelector('.nota a')).toBeNull();
  });

  it('CP-RNF070-53 sin pantalla pedida, o con una que no existe, no hay aviso y el periodo lleva al corte', async () => {
    const sinPedido = await cortesCon(undefined, [CORTE_7]);
    expect(aviso(sinPedido)).toBeUndefined();
    expect(periodo(sinPedido).getAttribute('href')).toBe('/cortes/7');

    TestBed.resetTestingModule();
    const desconocida = await cortesCon('constructor', [CORTE_7]);
    expect(aviso(desconocida)).toBeUndefined();
    expect(periodo(desconocida).getAttribute('href')).toBe('/cortes/7');
  });

  it('CP-RNF075-16 el periodo es el de los vales y no la semana; sin preparar, el corte por su número y cuándo se ven sus fechas (AP-442, AP-444)', async () => {
    const sinPreparar: CorteDeBanco = { ...CORTE_7, corteId: 8, valesDesde: null, valesHasta: null, insumosPorConciliar: 2 };
    const elemento = await cortesCon(undefined, [sinPreparar, CORTE_7]);
    const filas = Array.from(elemento.querySelectorAll('tbody tr'));
    expect(filas[0].querySelector('a.periodo')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Corte 8, por preparar');
    expect(filas[0].querySelector('.sin-fechas')?.textContent?.trim()).toBe('Las fechas de los vales se ven al prepararlo.');
    expect(filas[1].querySelector('a.periodo')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('12 al 16-nov-2026');
    expect(elemento.textContent).not.toContain('17-nov-2026');
  });

  it('CP-RNF070-300 cada fila lleva una acción y su menú; el motivo de no preparar va bajo «Archivos por preparar» (M12)', async () => {
    const conArchivos: CorteDeBanco = { ...CORTE_7, corteId: 8, insumosPorConciliar: 2, ultimaCorridaId: null, ultimaCorridaEstado: null };
    const abierto: CorteDeBanco = { ...CORTE_7, estado: 'ABIERTO', insumosPorConciliar: 0, ultimaCorridaId: 15, ultimaCorridaEstado: 'COMPLETADA' };
    const elemento = await cortesCon(undefined, [conArchivos, abierto, { ...abierto, corteId: 6, estado: 'CERRADO' }]);
    const filas = Array.from(elemento.querySelectorAll('tbody tr'));
    const visible = filas.map((fila) => /Preparar|Ver corte/.exec(fila.querySelector('.accion-de-la-fila')?.textContent ?? '')?.[0]);

    expect(visible).toEqual(['Preparar', 'Ver corte', 'Ver corte']);
    expect(filas.map((fila) => fila.querySelectorAll('.acciones .accion-de-la-fila, .acciones [mat-icon-button]').length)).toEqual([2, 2, 2]);
    expect(filas.map((fila) => fila.children[2].querySelector('.motivo')?.textContent ?? null)).toEqual([
      null,
      'Sin archivos nuevos que preparar',
      null,
    ]);
    expect(elemento.querySelector('td.acciones .motivo')).toBeNull();
  });
});

describe('Corridas: el avance y el fallo (incremento 4c)', () => {
  const CORTE_8: CorteDeBanco = { ...CORTE_7, corteId: 8, insumosPorConciliar: 2 };
  const avance = (cambios: Partial<Progreso>): Progreso => ({
    corridaId: 16,
    estado: 'EN_EJECUCION',
    paso: 'LECTURA',
    pasoEtiqueta: 'Lectura de los archivos',
    procesados: 1,
    total: 2,
    porcentaje: 50,
    etaSegundos: null,
    iniciadaAt: '2026-11-18T09:00:00-05:00',
    actualizadoAt: '2026-11-18T09:00:02-05:00',
    error: null,
    enCola: false,
    posicionEnCola: null,
    corriendo: null,
    ...cambios,
  });

  afterEach(() => TestBed.inject(ProgresoService).detener(16));

  it('CP-RNF070-113 al preparar, el avance llega del servicio común con su paso y su porcentaje (UXT-08)', async () => {
    const { elemento, http, estable } = await abrirCortes(undefined, [CORTE_8]);
    (elemento.querySelector('tbody button') as HTMLButtonElement).click();
    http.expectOne('/api/v1/corridas').flush({ corridaId: 16, estado: 'EN_EJECUCION' });
    await estable();
    http.expectOne('/api/v1/corridas/16/progreso').flush(avance({}));
    await estable();

    const tarjeta = elemento.querySelector('.en-curso') as HTMLElement;
    expect(tarjeta.textContent).toContain('Preparando el corte');
    expect(tarjeta.textContent).toContain('Lectura de los archivos: 1 de 2 · 50 %');
    http.expectNone('/api/v1/corridas/16');
  });

  it('CP-RNF070-204 mientras se envía, «Preparando…» sin responder a otro clic; en cola, sin barra, como en Errores (F10 y F11, AP-476)', async () => {
    const { elemento, http, estable } = await abrirCortes(undefined, [CORTE_8]);
    const preparar = elemento.querySelector('tbody button') as HTMLButtonElement;
    preparar.click();
    await estable();
    expect(preparar.textContent?.trim()).toBe('Preparando…');
    expect(preparar.getAttribute('aria-disabled')).toBe('true');
    preparar.click();
    const envio = http.match('/api/v1/corridas');
    expect(envio).toHaveLength(1);
    envio[0].flush({ corridaId: 16, estado: 'EN_EJECUCION' });
    await estable();
    expect(preparar.textContent?.trim()).toBe('Preparar');
    http.expectOne('/api/v1/corridas/16/progreso').flush(avance({ enCola: true, posicionEnCola: 2, porcentaje: 0, procesados: 0 }));
    await estable();

    const enCurso = elemento.querySelector('.en-curso') as HTMLElement;
    expect(enCurso.querySelector('mat-progress-bar')).toBeNull();
  });

  it('CP-RNF070-114 si la preparación falla, su aviso lo explica y ofrece volver a prepararla (UXA-31)', async () => {
    const { elemento, http, estable } = await abrirCortes(undefined, [CORTE_8]);
    (elemento.querySelector('tbody button') as HTMLButtonElement).click();
    http.expectOne('/api/v1/corridas').flush({ corridaId: 16, estado: 'EN_EJECUCION' });
    await estable();
    http.expectOne('/api/v1/corridas/16/progreso').flush(avance({ estado: 'FALLIDA', error: 'archivo ilegible' }));
    await estable();
    http.expectOne('/api/v1/corridas/16').flush({
      id: 16,
      tipo: 'PREPARACION',
      estado: 'FALLIDA',
      packVersion: '0.1.0',
      gitCommit: 'abc1234',
      iniciadaAt: '2026-11-18T09:00:00-05:00',
      finalizadaAt: '2026-11-18T09:00:05-05:00',
      resultados: null,
      montos: null,
      pctCruce: null,
      desglose: { comision: '0.00', iva: '0.00', renta: '0.00' },
      insumos: [],
    });
    await estable();
    http.expectOne('/api/v1/cortes?bancoId=1').flush([CORTE_8]);
    await estable();

    const aviso = elemento.querySelector('conc-alerta [role="alert"]') as HTMLElement;
    expect(aviso.textContent).toContain('La preparación falló');
    expect(aviso.textContent).toContain('En el paso «Lectura de los archivos»: archivo ilegible');
    const volver = Array.from(aviso.querySelectorAll('button')).find((boton) => boton.textContent?.includes('Volver a preparar'));
    (volver as HTMLButtonElement).click();
    const otra = http.expectOne('/api/v1/corridas');
    expect(otra.request.body).toEqual(expect.objectContaining({ corteId: 8 }));
  });
});

