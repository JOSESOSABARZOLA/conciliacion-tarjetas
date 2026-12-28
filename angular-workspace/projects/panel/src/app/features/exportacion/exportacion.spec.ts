import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { Exportacion as ExportacionDeLaApi, OpcionesDeExportacion, VistaPreviaDeExportacion } from '../../core/api/contrato';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { Sesion } from '../../core/sesion/sesion';
import { Exportacion } from './exportacion';

const OPCIONES: OpcionesDeExportacion = {
  plantillas: [{ plantilla: 'CXC', lineas: 14, total: '1520.30' }],
  erroresPendientes: 4,
  debilesPendientes: 0,
};

const GENERADA: ExportacionDeLaApi = {
  id: 21,
  grupoExport: '5b0e8b52-6f1e-4c55-9d5c-0d6f1e2b3a40',
  corteId: 7,
  plantilla: 'CXC',
  nombre: 'cxc-diners-2026-11-16-2026-12-03.csv',
  fechaContable: '2026-12-03',
  totalLineas: 14,
  totalValor: '1520.30',
  hash: 'a'.repeat(64),
  estado: 'GENERADA',
  generadaAt: '2026-12-03T15:00:00Z',
  numeroDocumentoErp: null,
  contabilizadoAt: null,
  errorDetalle: null,
};

async function abrir(lista: ExportacionDeLaApi[] = [], opciones: OpcionesDeExportacion = OPCIONES, opera = true) {
  await TestBed.configureTestingModule({
    imports: [Exportacion],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      // Quien opera, salvo en la prueba del auditor (AP-417, AP-425)
      { provide: Sesion, useValue: { tieneRol: () => opera, usuario: () => null } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Exportacion);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/cortes/7/exportacion/opciones').flush(opciones);
  http.expectOne('/api/v1/exportaciones?corteId=7').flush(lista);
  // Las dos respuestas se esperan juntas: hace falta una vuelta más para que la pantalla las pinte.
  await fixture.whenStable();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, http, elemento: fixture.nativeElement as HTMLElement };
}

/** Una acción del archivo: el paso que sigue, a la vista; las demás, en «Más acciones», que se pinta fuera. */
async function accion(fila: HTMLElement, texto: string, estable: () => Promise<unknown>): Promise<HTMLButtonElement> {
  const directa = boton(fila, texto);
  if (directa) {
    return directa;
  }
  fila.querySelector<HTMLButtonElement>('conc-acciones-de-fila button')?.click();
  await estable();
  return Array.from(document.querySelectorAll<HTMLButtonElement>('.mat-mdc-menu-panel button')).find(
    (b) => b.textContent?.trim() === texto,
  ) as HTMLButtonElement;
}

/** Tras una acción, la pantalla vuelve a pedir las opciones y la lista. */
function recargar(http: HttpTestingController, lista: ExportacionDeLaApi[]): void {
  http.expectOne('/api/v1/cortes/7/exportacion/opciones').flush(OPCIONES);
  http.expectOne('/api/v1/exportaciones?corteId=7').flush(lista);
}

function boton(elemento: HTMLElement, texto: string): HTMLButtonElement | undefined {
  return Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.trim() === texto);
}

/** Se escribe como dd/mm/aaaa (plan de la iteración 2, 1.4); a la API va como AAAA-MM-DD. */
function ponerFecha(elemento: HTMLElement): void {
  const fecha = elemento.querySelector('input[placeholder="dd/mm/aaaa"]') as HTMLInputElement;
  fecha.value = '03/12/2026';
  fecha.dispatchEvent(new Event('input'));
}

describe('Exportacion', () => {
  it('al enviar el formulario pide el archivo de cuentas por cobrar del corte, sin recargar la página', async () => {
    const { fixture, http, elemento } = await abrir();
    expect(elemento.textContent).toContain('USD 1.520,30');
    ponerFecha(elemento);

    const envio = new Event('submit', { cancelable: true });
    elemento.querySelector('form')?.dispatchEvent(envio);

    expect(envio.defaultPrevented).toBe(true);
    // Generar se confirma con la fecha contable y lo que hay por exportar, con las cifras del servidor (UXS-12)
    await fixture.whenStable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('03-dic-2026');
    expect(dialogo.textContent).toContain('14 líneas · USD 1.520,30');
    expect(dialogo.textContent).toContain('Sin vista previa');
    boton(dialogo, 'Generar')?.click();
    await fixture.whenStable();
    const generar = http.expectOne('/api/v1/exportaciones');
    expect(generar.request.body).toEqual({
      corteId: 7,
      fechaContable: '2026-12-03',
      plantillas: ['CXC'],
      confirmarParcial: false,
    });
  });

  it('CP-044-03-2 la vista previa muestra las reglas, el control contable del backend y las líneas del archivo', async () => {
    const { fixture, http, elemento } = await abrir();
    ponerFecha(elemento);
    boton(elemento, 'Ver la vista previa')?.click();
    const vista: VistaPreviaDeExportacion = {
      validaciones: [
        { regla: 'CORRIDA_CUADRA', ok: true, detalle: 'cuadra', lineasInvalidas: [] },
        { regla: 'ERRORES_ABIERTOS', ok: false, detalle: 'El corte tiene 4 errores abiertos', lineasInvalidas: [] },
      ],
      control: { banco: '2000.00', cxc: '1520.30', erroresMasSobrantes: '479.70', diferenciasAceptadas: '0.00', cuadra: true },
      preview: [{ plantilla: 'CXC', lineas: [{ nroLinea: 1, campos: { Cuenta: '1101', Valor: '100.00' } }] }],
    };
    const pedida = http.expectOne('/api/v1/exportaciones/previsualizar');
    expect(pedida.request.body.confirmarParcial).toBe(false);
    pedida.flush(vista);
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7/exportacion/opciones').flush(OPCIONES);
    http.expectOne('/api/v1/exportaciones?corteId=7').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();

    const texto = elemento.textContent ?? '';
    expect(texto).toContain('No cumple: sin errores abiertos, o se exporta solo lo conciliado — El corte tiene 4 errores abiertos');
    expect(texto).toContain('El corte tiene 4 errores abiertos');
    expect(texto).toContain('USD 479,70');
    expect(texto).toContain('Cuadra al centavo');
    const encabezados = Array.from(elemento.querySelectorAll('th')).map((th) => th.textContent?.trim());
    expect(encabezados).toEqual(expect.arrayContaining(['Línea', 'Cuenta', 'Valor']));
  });

  it('CP-RNF070-251 una regla que el panel no conoce sale con el detalle del servidor; con su código solo si no lo trae (M14)', async () => {
    const { fixture, http, elemento } = await abrir();
    ponerFecha(elemento);
    boton(elemento, 'Ver la vista previa')?.click();
    const regla = (codigo: string, ok: boolean, detalle: string) => ({ regla: codigo, ok, detalle, lineasInvalidas: [] });
    http.expectOne('/api/v1/exportaciones/previsualizar').flush({
      validaciones: [
        regla('LINEAS_COMPLETAS', true, 'Cada línea tiene cuenta, valor y documento'),
        regla('REGLA_NUEVA', true, 'Las fechas caen en el periodo'),
        regla('OTRA_REGLA', false, 'Falta la cuenta de la línea 2'),
        regla('SIN_DETALLE', true, ''),
      ],
      control: { banco: '2000.00', cxc: '1520.30', erroresMasSobrantes: '479.70', diferenciasAceptadas: '0.00', cuadra: true },
      preview: [],
    } satisfies VistaPreviaDeExportacion);
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7/exportacion/opciones').flush(OPCIONES);
    http.expectOne('/api/v1/exportaciones?corteId=7').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();

    const texto = (elemento.textContent ?? '').replace(/\s+/g, ' ');
    expect(texto).toContain('Cumple: todas las líneas llevan su cuenta, su valor y su documento');
    expect(texto).toContain('Cumple: Las fechas caen en el periodo');
    expect(texto).toContain('No cumple: Falta la cuenta de la línea 2');
    // El detalle hace de nombre: no se repite detrás
    expect(texto.split('Falta la cuenta de la línea 2')).toHaveLength(2);
    expect(texto).toContain('Cumple: SIN_DETALLE');
    expect(texto).not.toMatch(/LINEAS_COMPLETAS|REGLA_NUEVA|OTRA_REGLA/);
  });

  it('CP-046-01-2 las acciones siguen EST-07 y anular manda la confirmación de que el ERP no lo importó', async () => {
    const contabilizada: ExportacionDeLaApi = {
      ...GENERADA,
      id: 20,
      estado: 'CONTABILIZADA',
      numeroDocumentoErp: 'BC-0001',
    };
    const { fixture, http, elemento } = await abrir([GENERADA, contabilizada]);
    const filas = elemento.querySelectorAll('.comprobante');
    expect(filas[0].textContent).toContain('Marcar entregado');
    // «Anular», separado en «Más acciones» (UXI-26)
    expect(filas[0].textContent).not.toContain('Anular');
    expect(filas[0].querySelector('conc-acciones-de-fila button')?.getAttribute('aria-label')).toBe(
      `Más acciones de ${GENERADA.nombre}`,
    );
    expect(filas[0].textContent).not.toContain('Registrar documento');
    expect(filas[1].textContent).toContain('BC-0001');
    expect(filas[1].querySelector('conc-acciones-de-fila')).toBeNull();
    expect(filas[1].textContent).not.toContain('Marcar entregado');
    expect(filas[1].querySelector('[aria-current="step"]')?.textContent).toContain('Contabilizado');

    (await accion(filas[0] as HTMLElement, 'Anular', () => fixture.whenStable())).click();
    await fixture.whenStable();
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('cxc-diners-2026-11-16-2026-12-03.csv');
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'Se generó con la fecha equivocada';
    motivo.dispatchEvent(new Event('input'));
    (dialogo.querySelector('input[type="checkbox"]') as HTMLInputElement).click();
    boton(dialogo, 'Anular')?.click();
    await fixture.whenStable();

    const anular = http.expectOne('/api/v1/exportaciones/21/anular');
    expect(anular.request.body).toEqual({
      motivo: 'Se generó con la fecha equivocada',
      confirmaNoImportadaEnErp: true,
    });
  });

  it('CP-RNF070-241 el ciclo del archivo va en vertical con lo que se sabe: cuándo se generó y cuándo se contabilizó (UXI-26)', async () => {
    const { elemento } = await abrir([
      { ...GENERADA, estado: 'CONTABILIZADA', generadaAt: '2026-12-16T16:05:00Z', contabilizadoAt: '2026-12-17T15:00:00Z', numeroDocumentoErp: 'BC-0001' },
    ]);
    const pasos = Array.from(elemento.querySelectorAll('.ciclo li')).map((paso) => paso.textContent?.replace(/\s+/g, ' ').trim());
    expect(pasos).toEqual([
      'Hecho: Generado 16-dic-2026 11:05',
      'Hecho: Entregado al ERP',
      'Hecho: Contabilizado 17-dic-2026 10:00',
    ]);
  });

  it('CP-RNF070-41 sin líneas por exportar, «Generar» se deshabilita y dice por qué, aunque no queden errores', async () => {
    const { elemento } = await abrir([], {
      ...OPCIONES,
      plantillas: [{ plantilla: 'CXC', lineas: 0, total: '0.00' }],
      erroresPendientes: 0,
    });

    const generar = Array.from(elemento.querySelectorAll('button')).find((b) =>
      b.textContent?.includes('Generar'),
    ) as HTMLButtonElement;
    // Deshabilitado sin perder el foco (UXK-12)
    expect(generar.getAttribute('aria-disabled')).toBe('true');
    const motivo = elemento.querySelector(`#${generar.getAttribute('aria-describedby')}`);
    expect(motivo?.textContent).toBe('Todo lo conciliado ya está en un archivo generado.');
  });

  it('CP-RNF070-104 el auditor consulta sin actuar: ve las validaciones y los archivos, no genera, ni descarga, ni tiene acciones (AP-417)', async () => {
    const { elemento } = await abrir([GENERADA], OPCIONES, false);

    expect(elemento.textContent).toContain('Consulta: las acciones sobre el archivo para el ERP las hace quien opera.');
    expect(elemento.querySelector('form')).toBeNull();
    expect(boton(elemento, 'Generar el archivo')).toBeUndefined();
    expect(elemento.querySelector('a[download]')).toBeNull();
    expect(elemento.querySelector('conc-acciones-de-fila')).toBeNull();
    expect(elemento.textContent).toContain('Antes de generar');
    expect(elemento.textContent).toContain(GENERADA.nombre);
  });

  it('CP-RNF070-130 «Antes de generar» va primero y pone arriba lo que bloquea', async () => {
    const { elemento } = await abrir();
    const secciones = Array.from(elemento.querySelectorAll('section.seccion h2')).map((h2) => h2.textContent?.trim());
    expect(secciones.slice(0, 2)).toEqual(['Antes de generar', 'Generar un archivo nuevo']);
    const condiciones = Array.from(elemento.querySelectorAll('.condiciones li'));
    expect(condiciones[0].classList).toContain('no-cumple');
    expect(condiciones[0].textContent).toContain('4 errores abiertos');
    expect(condiciones[0].querySelector('a')?.getAttribute('href')).toBe('/cortes/7/errores');
  });

  it('CP-RNF070-131 si una acción sobre un archivo falla, el error se explica junto a él', async () => {
    const { fixture, http, elemento } = await abrir([GENERADA]);
    boton(elemento.querySelector('.comprobante') as HTMLElement, 'Marcar entregado')?.click();
    await fixture.whenStable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Marcar entregado')?.click();
    await fixture.whenStable();
    http.expectOne('/api/v1/exportaciones/21/depositada').flush(
      { title: 'Conflicto', quePaso: 'El archivo ya no está generado.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(elemento.querySelector('.comprobante conc-diagnostico')?.textContent).toContain('El archivo ya no está generado.');
  });

  /** UXQ-09: los caminos de las acciones contables que no tenían prueba. */
  it('CP-046-01-3 «Marcar entregado» se confirma, avisa al servidor y vuelve a pedir la lista', async () => {
    const { fixture, http, elemento } = await abrir([GENERADA]);
    boton(elemento.querySelector('.comprobante') as HTMLElement, 'Marcar entregado')?.click();
    await fixture.whenStable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('queda entregado al ERP');
    boton(dialogo, 'Marcar entregado')?.click();
    await fixture.whenStable();
    http.expectOne('/api/v1/exportaciones/21/depositada').flush({ estado: 'DEPOSITADA' });
    await new Promise((listo) => setTimeout(listo, 0));
    recargar(http, [{ ...GENERADA, estado: 'DEPOSITADA' }]);
    await fixture.whenStable();
    expect(document.querySelector('mat-snack-bar-container')?.textContent).toContain(
      'cxc-diners-2026-11-16-2026-12-03.csv marcado como entregado al ERP.',
    );
  });

  it('CP-046-01-4 «Registrar documento» manda el número y la fecha del diálogo; cancelar no manda nada', async () => {
    const depositada: ExportacionDeLaApi = { ...GENERADA, estado: 'DEPOSITADA' };
    const { fixture, http, elemento } = await abrir([depositada]);
    const fila = elemento.querySelector('.comprobante') as HTMLElement;

    (await accion(fila, 'Registrar documento', () => fixture.whenStable())).click();
    await fixture.whenStable();
    boton(document.querySelector('conc-registrar-documento') as HTMLElement, 'Cancelar')?.click();
    await fixture.whenStable();
    http.expectNone('/api/v1/exportaciones/21/documento-erp');

    (await accion(fila, 'Registrar documento', () => fixture.whenStable())).click();
    await fixture.whenStable();
    const dialogo = document.querySelector('conc-registrar-documento') as HTMLElement;
    const [numero, fecha] = Array.from(dialogo.querySelectorAll('input'));
    numero.value = 'DOC-SINT-0042';
    numero.dispatchEvent(new Event('input'));
    fecha.value = '17/12/2026';
    fecha.dispatchEvent(new Event('input'));
    boton(dialogo, 'Registrar')?.click();
    await fixture.whenStable();
    const registro = http.expectOne('/api/v1/exportaciones/21/documento-erp');
    expect(registro.request.body).toEqual({ numeroDocumentoErp: 'DOC-SINT-0042', fechaImportacion: '2026-12-17' });
  });

  it('CP-046-01-5 «Registrar rechazo» manda lo que dijo el ERP', async () => {
    const depositada: ExportacionDeLaApi = { ...GENERADA, estado: 'DEPOSITADA' };
    const { fixture, http, elemento } = await abrir([depositada]);
    (await accion(elemento.querySelector('.comprobante') as HTMLElement, 'Registrar rechazo', () => fixture.whenStable())).click();
    await fixture.whenStable();
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const detalle = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    detalle.value = 'La cuenta contable no existe';
    detalle.dispatchEvent(new Event('input'));
    boton(dialogo, 'Registrar')?.click();
    await fixture.whenStable();
    const rechazo = http.expectOne('/api/v1/exportaciones/21/fallida');
    expect(rechazo.request.body).toEqual({ errorDetalle: 'La cuenta contable no existe' });
  });

  it('CP-046-01-6 el archivo se descarga con su nombre y, si falla, el error se explica junto a él (UXA-21)', async () => {
    const { fixture, elemento } = await abrir([GENERADA]);
    const descargar = vi.spyOn(TestBed.inject(DescargaArchivoService), 'descargar').mockResolvedValueOnce(undefined);
    const fila = elemento.querySelector('.comprobante') as HTMLElement;
    boton(fila, 'Descargar')?.click();
    await fixture.whenStable();
    expect(descargar).toHaveBeenCalledWith('/api/v1/exportaciones/21/archivo', 'cxc-diners-2026-11-16-2026-12-03.csv');

    descargar.mockRejectedValueOnce(
      new HttpErrorResponse({ status: 404, error: { status: 404, quePaso: 'El archivo ya no está en el almacén' } }),
    );
    boton(fila, 'Descargar')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(elemento.querySelector('conc-diagnostico')?.textContent).toContain('El archivo ya no está en el almacén');
  });

  it('CP-RNF070-256 un archivo generado lo dice una alerta con las cifras del servidor y «Descargar», también al volver a entrar (N06)', async () => {
    const { fixture, elemento } = await abrir([GENERADA]);
    const aviso = elemento.querySelector('.archivos-listos') as HTMLElement;
    expect(aviso.querySelector('.titulo')?.textContent).toBe('El archivo está listo: 14 líneas por USD 1.520,30');
    expect(aviso.textContent).toContain(GENERADA.nombre);
    // Ya estaba al entrar: no se anuncia
    expect(aviso.querySelector('.alerta')?.getAttribute('role')).toBe('note');

    // Si la descarga falla, el error va donde se pidió, no abajo junto a su archivo
    vi.spyOn(TestBed.inject(DescargaArchivoService), 'descargar').mockRejectedValueOnce(
      new HttpErrorResponse({ status: 404, error: { status: 404, quePaso: 'El archivo ya no está en el almacén' } }),
    );
    boton(aviso, 'Descargar')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(elemento.querySelector('.archivos-listos + conc-diagnostico')?.textContent).toContain('El archivo ya no está en el almacén');
    expect(elemento.querySelector('.comprobante conc-diagnostico')).toBeNull();
  });

  it('CP-RNF070-256 al generar, la alerta se anuncia y no sale el aviso breve; entregado el archivo, desaparece (N06)', async () => {
    const { fixture, http, elemento } = await abrir();
    expect(elemento.querySelector('.archivos-listos')).toBeNull();
    ponerFecha(elemento);
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Generar')?.click();
    await fixture.whenStable();
    http.expectOne('/api/v1/exportaciones').flush({ archivos: [GENERADA] });
    await new Promise((listo) => setTimeout(listo, 0));
    recargar(http, [GENERADA]);
    await fixture.whenStable();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(elemento.querySelector('.archivos-listos .alerta')?.getAttribute('role')).toBe('status');
    expect(document.querySelector('mat-snack-bar-container')).toBeNull();

    TestBed.resetTestingModule();
    const entregado = await abrir([{ ...GENERADA, estado: 'DEPOSITADA' }]);
    expect(entregado.elemento.querySelector('.archivos-listos')).toBeNull();
  });

  it('CP-RNF070-257 mientras el ERP tenga rechazado un archivo, una advertencia ofrece anularlo; quien consulta no la ve (N06)', async () => {
    const rechazada: ExportacionDeLaApi = { ...GENERADA, estado: 'FALLIDA', errorDetalle: 'La cuenta contable no existe' };
    const { fixture, elemento } = await abrir([rechazada]);
    const aviso = elemento.querySelector('.archivos-rechazados') as HTMLElement;
    expect(aviso.querySelector('.alerta')?.classList).toContain('alerta--advertencia');
    expect(aviso.querySelector('.titulo')?.textContent).toBe('El ERP rechazó el archivo');
    boton(aviso, 'Anular el archivo…')?.click();
    await fixture.whenStable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('Confirmo que el ERP no importó este archivo');
    expect(dialogo.textContent).toContain(rechazada.nombre);

    TestBed.resetTestingModule();
    const auditor = await abrir([rechazada], OPCIONES, false);
    expect(auditor.elemento.querySelector('.archivos-rechazados')).toBeNull();
  });
});
