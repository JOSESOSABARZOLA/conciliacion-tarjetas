import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CorteDetalle, Exportable, Pagina } from '../../core/api/contrato';
import { Avisos } from '../../core/avisos/avisos';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { Sesion } from '../../core/sesion/sesion';
import { Exportables } from './exportables';

const PAGINA: Pagina<Exportable> = {
  content: [
    {
      id: 3,
      tipo: 'ERRORES_NO_CRUZADOS',
      bancoId: 1,
      periodo: '2026-11-16 a 2026-11-30',
      corridaId: 12,
      totalFilas: 4,
      hash: 'b'.repeat(64),
      generadoAt: '2026-12-03T15:00:00Z',
      generadoPor: 'Analista de pruebas',
    },
  ],
  page: 0,
  size: 50,
  totalElements: 1,
  totalPages: 1,
};

const CORRIDA: CorteDetalle['corridas'][number] = {
  id: 12,
  bancoId: 1,
  corteId: 7,
  tipo: 'CONCILIACION',
  estado: 'COMPLETADA',
  iniciadaAt: '2026-12-01T10:00:00-05:00',
  finalizadaAt: '2026-12-01T10:00:20-05:00',
  cuadra: true,
  pctCruce: '73.68',
};

const CORTE = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-16',
  fechaHasta: '2026-11-30',
  valesDesde: '2026-11-17',
  valesHasta: '2026-11-29',
  checklistCierre: { debilesPendientes: 0 },
  etapas: { conciliada: true },
  corridas: [CORRIDA],
} as unknown as CorteDetalle;

/** Del estado de cuenta solo se usa si la plantilla ya se puede bajar. */
const PAGADO = { bancoListo: true, liquidacionesPorDecidir: 0, confirmadas: 2, confirmadasConDiferencia: 0 };

const CON_LA_CONCILIACION = ['Vales sin conciliar', 'Funciones AX: con error', 'Funciones AX: procesados', 'Asiento de cobro'];

const turno = () => new Promise((listo) => setTimeout(listo, 0));

async function abrir({ corte = CORTE, resumen = PAGADO as object | null, opera = true, descargar = vi.fn().mockResolvedValue(undefined) } = {}) {
  const exito = vi.fn();
  await TestBed.configureTestingModule({
    imports: [Exportables],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { tieneRol: () => opera } },
      { provide: DescargaArchivoService, useValue: { descargar } },
      { provide: Avisos, useValue: { exito } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Exportables);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/cortes/7').flush(corte);
  await turno();
  if (opera) {
    const estadoDeCuenta = http.expectOne('/api/v1/cortes/7/estado-cuenta');
    if (resumen) {
      estadoDeCuenta.flush({ resumen });
    } else {
      estadoDeCuenta.flush(null, { status: 503, statusText: 'No disponible' });
    }
  } else {
    http.expectNone('/api/v1/cortes/7/estado-cuenta');
  }
  const historial = () => http.expectOne((peticion) => peticion.url === '/api/v1/exportables');
  const primera = historial();
  expect(primera.request.params.get('bancoId')).toBe('1');
  primera.flush(PAGINA);
  await turno();
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  const fila = (nombre: string) =>
    Array.from(elemento.querySelectorAll<HTMLElement>('.reportes > li')).find((li) => li.querySelector('h3')?.textContent?.trim() === nombre) as HTMLElement;
  const boton = (nombre: string) => fila(nombre).querySelector('button') as HTMLButtonElement;
  const espera = (nombre: string): string | null => {
    const partes = Array.from(fila(nombre).querySelectorAll('.espera > span, .espera > a'), (parte) => parte.textContent?.trim());
    return partes.length > 0 ? partes.join(' ') : null;
  };
  const estable = async () => {
    await turno();
    await fixture.whenStable();
  };
  return { http, elemento, fila, boton, espera, estable, historial, descargar, exito };
}

describe('Reportes del corte (SCR-015; N13 a N16)', () => {
  it('CP-RNF070-288 reúne los diez reportes por quién los usa; «Vales sin conciliar» no va con lo que se envía al liquidador', async () => {
    const { elemento, boton } = await abrir();
    expect(elemento.querySelector('h1')?.textContent?.trim()).toBe('Reportes');
    const grupos = Array.from(elemento.querySelectorAll('section'))
      .filter((seccion) => seccion.querySelector('.reportes'))
      .map((seccion) => [seccion.querySelector('h2')?.textContent?.trim(), Array.from(seccion.querySelectorAll('h3')).map((h3) => h3.textContent?.trim())]);
    expect(grupos).toEqual([
      ['Para el liquidador', ['Reporte para el liquidador']],
      ['Para el ERP y contabilidad', [...CON_LA_CONCILIACION, 'Plantilla de apoyo']],
      ['Para el control del corte', ['Libro de cuadre', 'Resumen de la corrida 12', 'Lo conciliado', 'Los errores']],
    ]);
    expect(elemento.querySelectorAll('.reportes button[aria-disabled="true"]')).toHaveLength(0);
    expect(boton('Libro de cuadre').getAttribute('aria-label')).toBe('Descargar Libro de cuadre');
    // El CSV del ERP solo se enlaza: tiene su propio ciclo
    expect(elemento.querySelector('.aparte a')?.getAttribute('href')).toBe('/cortes/7/erp');
  });

  it('CP-052-01-5 y CP-052-01-9 cada reporte se pide a su ruta', async () => {
    const { elemento, estable, descargar, http } = await abrir();
    for (const boton of Array.from(elemento.querySelectorAll<HTMLButtonElement>('.reportes button'))) {
      boton.click();
      await estable();
    }
    expect(descargar.mock.calls).toEqual([
      ['/api/v1/cortes/7/reporte-banco.xlsx', 'reporte-banco.xlsx'],
      ['/api/v1/cortes/7/rechazados-banco.xlsx', 'rechazados-banco.xlsx'],
      ['/api/v1/cortes/7/pendientes-ax.xlsx', 'pendientes-ax.xlsx'],
      ['/api/v1/cortes/7/procesados-ax.xlsx', 'procesados-ax.xlsx'],
      ['/api/v1/cortes/7/asiento-cobro.xlsx', 'asiento-cobro.xlsx'],
      ['/api/v1/cortes/7/plantilla.xlsx', 'plantilla.xlsx'],
      ['/api/v1/cortes/7/libro-de-cuadre.xlsx', 'libro-de-cuadre.xlsx'],
      ['/api/v1/corridas/12/resumen.xlsx', 'resumen-de-la-corrida.xlsx'],
      ['/api/v1/cortes/7/exportables/conciliado.xlsx', 'conciliado.xlsx'],
      ['/api/v1/cortes/7/exportables/errores.xlsx', 'errores.xlsx'],
    ]);
    // Solo los dos que se archivan vuelven a leer el historial
    expect(http.match((peticion) => peticion.url === '/api/v1/exportables')).toHaveLength(2);
  });

  it('CP-RNF070-289 quien no opera ve solo los reportes que su rol puede bajar (D-T2)', async () => {
    const { elemento } = await abrir({ opera: false });
    expect(Array.from(elemento.querySelectorAll('.reportes h3')).map((h3) => h3.textContent?.trim())).toEqual([
      'Libro de cuadre',
      'Resumen de la corrida 12',
      'Lo conciliado',
      'Los errores',
    ]);
  });

  it.each([
    ['CP-052-01-10', 'dos cruces', { ...CORTE, checklistCierre: { debilesPendientes: 2 } }, 'Falta decidir 2 cruces. Revisar los cruces', '/cortes/7/cruces'],
    ['CP-RNF070-290', 'un cruce', { ...CORTE, checklistCierre: { debilesPendientes: 1 } }, 'Falta decidir 1 cruce. Revisar los cruces', '/cortes/7/cruces'],
    ['CP-052-01-11', 'sin conciliar', { ...CORTE, etapas: { conciliada: false } }, 'Falta conciliar con las cuentas por cobrar. Ir a General', '/cortes/7'],
    ['CP-RNF070-291', 'en curso', { ...CORTE, corridas: [{ ...CORRIDA, id: 13, estado: 'EN_EJECUCION' }, CORRIDA] }, 'Hay una corrida en curso: espere a que termine. Ver el avance', '/cortes/7'],
    ['CP-RNF070-292', 'la última falló', { ...CORTE, corridas: [{ ...CORRIDA, id: 13, estado: 'FALLIDA' }, CORRIDA] }, 'La última corrida falló. Ir a General', '/cortes/7'],
  ])('%s con %s, los cuatro de la conciliación quedan a la vista, deshabilitados y con su motivo (N15)', async (_caso, _que, corte, motivo, destino) => {
    const { boton, espera, fila, descargar, estable } = await abrir({ corte: corte as unknown as CorteDetalle });
    for (const nombre of CON_LA_CONCILIACION) {
      expect(espera(nombre)).toBe(motivo);
      expect(fila(nombre).querySelector('.espera a')?.getAttribute('href')).toBe(destino);
      expect(boton(nombre).getAttribute('aria-disabled')).toBe('true');
      const descripcion = fila(nombre).querySelector(`#${boton(nombre).getAttribute('aria-describedby')}`);
      expect(motivo).toContain(descripcion?.textContent?.trim());
    }
    boton('Asiento de cobro').click();
    await estable();
    expect(descargar).not.toHaveBeenCalled();
    // Los que no dependen de la conciliación siguen disponibles; el resumen, el de la última completada
    expect(espera('Reporte para el liquidador')).toBeNull();
    expect(espera('Resumen de la corrida 12')).toBeNull();
  });

  it.each([
    ['sin estado de cuenta', { ...PAGADO, bancoListo: false }, 'Falta cargar y decidir el estado de cuenta.'],
    ['por decidir', { ...PAGADO, bancoListo: false, liquidacionesPorDecidir: 3 }, 'Falta decidir 3 liquidaciones.'],
    ['sin pagos', { ...PAGADO, confirmadas: 0 }, 'El banco todavía no pagó ninguna liquidación.'],
    ['sin poder leerlo', null, 'No se pudo comprobar el estado de cuenta.'],
  ])('CP-RNF070-293 la plantilla %s dice qué falta y lleva al estado de cuenta (N15)', async (_que, resumen, motivo) => {
    const { espera, fila, boton } = await abrir({ resumen });
    expect(espera('Plantilla de apoyo')).toBe(`${motivo} Ir a Estado de cuenta`);
    expect(fila('Plantilla de apoyo').querySelector('.espera a')?.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(boton('Plantilla de apoyo').getAttribute('aria-disabled')).toBe('true');
    expect(espera('Asiento de cobro')).toBeNull();
  });

  it('CP-RNF070-294 sin corridas completadas, el resumen queda a la vista con su motivo', async () => {
    const { espera } = await abrir({ corte: { ...CORTE, corridas: [] } });
    expect(espera('Resumen de la corrida')).toBe('Todavía no hay una corrida completada. Ir a General');
  });

  it('CP-RNF070-295 cada fila prepara lo suyo: dos a la vez, una sola petición por reporte, y al terminar lo dice (N16)', async () => {
    const terminar: (() => void)[] = [];
    const descargar = vi.fn(() => new Promise<void>((listo) => terminar.push(listo)));
    const { boton, estable, exito, http, historial } = await abrir({ descargar });
    boton('Lo conciliado').focus();
    boton('Lo conciliado').click();
    boton('Lo conciliado').click();
    await estable();
    expect(boton('Lo conciliado').textContent).toContain('Preparando…');
    expect(boton('Lo conciliado').disabled).toBe(false);
    expect(boton('Libro de cuadre').getAttribute('aria-disabled')).not.toBe('true');
    boton('Libro de cuadre').click();
    await estable();
    expect(descargar).toHaveBeenCalledTimes(2);

    terminar[1]();
    await estable();
    expect(exito).toHaveBeenCalledWith('Descarga lista: Libro de cuadre.');
    expect(boton('Lo conciliado').textContent).toContain('Preparando…');
    http.expectNone((peticion) => peticion.url === '/api/v1/exportables');
    terminar[0]();
    await estable();
    historial().flush(PAGINA);
    expect(boton('Lo conciliado').textContent?.trim()).toBe('Descargar');
  });

  it('CP-052-01-12 si una descarga falla, se explica en su fila; «Volver a intentar» devuelve el foco a su botón (N16)', async () => {
    const descargar = vi.fn().mockRejectedValueOnce(
      new HttpErrorResponse({ status: 409, error: { quePaso: 'El corte no tiene pagos confirmados', queHacer: 'Revise el banco' } }),
    );
    const { elemento, boton, fila, estable } = await abrir({ descargar });
    document.body.appendChild(elemento);
    boton('Asiento de cobro').click();
    await estable();
    expect(fila('Asiento de cobro').querySelector('conc-diagnostico')?.textContent).toContain('El corte no tiene pagos confirmados');
    expect(elemento.querySelectorAll('conc-diagnostico')).toHaveLength(1);

    const reintentar = Array.from(fila('Asiento de cobro').querySelectorAll('button')).find((b) => b.textContent?.includes('Volver a intentar'));
    reintentar?.click();
    expect(document.activeElement).toBe(boton('Asiento de cobro'));
    await estable();
    expect(descargar).toHaveBeenCalledTimes(2);
    expect(fila('Asiento de cobro').querySelector('conc-diagnostico')).toBeNull();
    elemento.remove();
  });

  it('CP-052-01-2 el historial del liquidador, con su huella, dice qué se archiva', async () => {
    const { elemento } = await abrir();
    const texto = elemento.querySelector('[aria-labelledby="titulo-historial"]')?.textContent?.replace(/\s+/g, ' ') ?? '';
    expect(texto).toContain('Solo se archivan «Lo conciliado» y «Los errores»');
    // El mismo nombre que en su fila de arriba
    expect(elemento.querySelector('tbody td')?.textContent?.trim()).toBe('Los errores');
    expect(elemento.querySelector('conc-copiable')).not.toBeNull();
  });

  it('CP-RNF070-133 volver a descargar un archivado pide sus bytes y, si falla, lo explica junto a su fila', async () => {
    const descargar = vi.fn().mockRejectedValue(new HttpErrorResponse({ status: 409 }));
    const { elemento, estable } = await abrir({ descargar });
    (elemento.querySelector('tbody button[aria-label^="Volver a descargar"]') as HTMLButtonElement).click();
    await estable();
    expect(descargar).toHaveBeenCalledWith('/api/v1/exportables/3/archivo', 'exportable-3.xlsx');
    expect(elemento.querySelector('tr.error-de-fila conc-diagnostico')).not.toBeNull();
  });
});
