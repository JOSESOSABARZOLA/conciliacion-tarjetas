import { CorteActual } from '../corte/corte-actual';
import { Provider, signal } from '@angular/core';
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

async function abrir(lista: ExportacionDeLaApi[] = [], opciones: OpcionesDeExportacion = OPCIONES, opera = true, otros: Provider[] = []) {
  await TestBed.configureTestingModule({
    imports: [Exportacion],
    providers: [
      ...otros,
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

const VISTA_EN_ORDEN: VistaPreviaDeExportacion = {
  validaciones: [{ regla: 'CORRIDA_CUADRA', ok: true, detalle: 'cuadra', lineasInvalidas: [] }],
  control: { banco: '2000.00', cxc: '1520.30', erroresMasSobrantes: '479.70', diferenciasAceptadas: '0.00', cuadra: true },
  preview: [{ plantilla: 'CXC', lineas: [{ nroLinea: 1, campos: { Cuenta: '1101', Valor: '100.00' } }] }],
};

async function abrirGenerar(elemento: HTMLElement, estable: () => Promise<unknown>): Promise<HTMLElement> {
  boton(elemento, 'Generar un archivo nuevo')?.click();
  await estable();
  return document.querySelector('conc-generar-archivo') as HTMLElement;
}

/** La vista previa espera a que se termine de escribir la fecha. */
const espera = () => new Promise((listo) => setTimeout(listo, 350));

describe('Exportacion', () => {
  it('CP-RNF070-282 generar va en una sola ventana: la vista previa se pide al elegir la fecha y, con todo en orden, genera sin otra confirmación (N11)', async () => {
    const { fixture, http, elemento } = await abrir();
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    const generar = boton(ventana, 'Generar el archivo') as HTMLButtonElement;
    const motivo = () => ventana.querySelector('#motivo-generar')?.textContent?.trim();
    expect(ventana.textContent).toContain('USD 1.520,30');
    // Sin fecha no hay vista previa que pedir
    http.expectNone('/api/v1/exportaciones/previsualizar');
    expect(motivo()).toBe('Elija la fecha contable.');
    expect(generar.getAttribute('aria-disabled')).toBe('true');

    ponerFecha(ventana);
    await espera();
    const primera = http.expectOne('/api/v1/exportaciones/previsualizar');
    expect(primera.request.body).toEqual({ corteId: 7, fechaContable: '2026-12-03', plantillas: ['CXC'], confirmarParcial: false });
    // La casilla la vuelve a pedir y la anterior se cancela
    (ventana.querySelector('conc-antes-de-generar input[type="checkbox"]') as HTMLInputElement).click();
    expect(primera.cancelled).toBe(true);
    await fixture.whenStable();
    expect(motivo()).toBe('Preparando la vista previa…');
    await espera();
    const segunda = http.expectOne('/api/v1/exportaciones/previsualizar');
    expect(segunda.request.body.confirmarParcial).toBe(true);
    segunda.flush(VISTA_EN_ORDEN);
    await fixture.whenStable();
    expect(motivo()).toBe('');
    expect(generar.getAttribute('aria-disabled')).not.toBe('true');

    const envio = new Event('submit', { cancelable: true });
    ventana.querySelector('form')?.dispatchEvent(envio);
    ventana.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    expect(envio.defaultPrevented).toBe(true);
    const peticion = http.expectOne('/api/v1/exportaciones');
    expect(peticion.request.body).toEqual({ corteId: 7, fechaContable: '2026-12-03', plantillas: ['CXC'], confirmarParcial: true });
    // Si falla, se dice dentro y se conserva lo elegido
    peticion.flush({ status: 409, quePaso: 'Hay una corrida en curso.' }, { status: 409, statusText: 'Conflict' });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(ventana.querySelector('conc-diagnostico')?.textContent).toContain('Hay una corrida en curso.');
    expect((ventana.querySelector('input[placeholder="dd/mm/aaaa"]') as HTMLInputElement).value).toBe('03/12/2026');
  });

  it('CP-RNF070-283 si la vista previa falla, se dice en la ventana con «Volver a intentar» y no se puede generar (N11)', async () => {
    const { fixture, http, elemento } = await abrir([], { ...OPCIONES, erroresPendientes: 0 });
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    ponerFecha(ventana);
    await espera();
    http.expectOne('/api/v1/exportaciones/previsualizar').flush(null, { status: 503, statusText: 'No disponible' });
    await fixture.whenStable();
    expect(ventana.querySelector('.vista-previa conc-diagnostico')).not.toBeNull();
    expect(ventana.querySelector('#motivo-generar')?.textContent).toContain('Sin la vista previa no se puede generar');
    boton(ventana, 'Volver a intentar')?.click();
    await new Promise((listo) => setTimeout(listo, 10));
    http.expectOne('/api/v1/exportaciones/previsualizar').flush(VISTA_EN_ORDEN);
    await fixture.whenStable();
    expect(ventana.querySelector('conc-diagnostico')).toBeNull();
    expect(ventana.querySelector('#motivo-generar')?.textContent?.trim()).toBe('');
  });

  it('CP-044-03-2 la vista previa muestra las reglas, el control contable del backend y las líneas del archivo', async () => {
    const { fixture, http, elemento } = await abrir();
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    ponerFecha(ventana);
    await espera();
    http.expectOne('/api/v1/exportaciones/previsualizar').flush({
      ...VISTA_EN_ORDEN,
      validaciones: [
        { regla: 'CORRIDA_CUADRA', ok: true, detalle: 'cuadra', lineasInvalidas: [] },
        { regla: 'BANCO_LISTO', ok: false, detalle: 'Faltan 2 liquidaciones por decidir', lineasInvalidas: [] },
        { regla: 'ERRORES_ABIERTOS', ok: false, detalle: 'El corte tiene 4 errores abiertos', lineasInvalidas: [] },
      ],
    } satisfies VistaPreviaDeExportacion);
    await fixture.whenStable();

    const texto = (ventana.textContent ?? '').replace(/\s+/g, ' ');
    expect(texto).toContain('No cumple: el estado de cuenta está decidido — Faltan 2 liquidaciones por decidir');
    // Los errores abiertos ya están arriba, con su casilla: no se repiten
    expect(texto.split('4 errores abiertos')).toHaveLength(3);
    expect(texto).toContain('USD 479,70');
    expect(texto).toContain('Cuadra al centavo');
    const encabezados = Array.from(ventana.querySelectorAll('th')).map((th) => th.textContent?.trim());
    expect(encabezados).toEqual(['Línea', 'Cuenta', 'Valor']);
    // Una regla sin cumplir no deja generar, aunque se marque la casilla
    (ventana.querySelector('conc-antes-de-generar input[type="checkbox"]') as HTMLInputElement).click();
    await espera();
    http.expectOne('/api/v1/exportaciones/previsualizar').flush({
      ...VISTA_EN_ORDEN,
      validaciones: [{ regla: 'BANCO_LISTO', ok: false, detalle: 'Faltan 2 liquidaciones por decidir', lineasInvalidas: [] }],
    } satisfies VistaPreviaDeExportacion);
    await fixture.whenStable();
    expect(ventana.querySelector('#motivo-generar')?.textContent).toContain('Hay reglas que no se cumplen');
  });

  it('CP-RNF070-251 una regla que el panel no conoce sale con el detalle del servidor; con su código solo si no lo trae (M14)', async () => {
    const { fixture, http, elemento } = await abrir();
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    ponerFecha(ventana);
    await espera();
    const regla = (codigo: string, ok: boolean, detalle: string) => ({ regla: codigo, ok, detalle, lineasInvalidas: [] });
    http.expectOne('/api/v1/exportaciones/previsualizar').flush({
      ...VISTA_EN_ORDEN,
      validaciones: [
        regla('LINEAS_COMPLETAS', true, 'Cada línea tiene cuenta, valor y documento'),
        regla('REGLA_NUEVA', true, 'Las fechas caen en el periodo'),
        regla('OTRA_REGLA', false, 'Falta la cuenta de la línea 2'),
        regla('SIN_DETALLE', true, ''),
      ],
      preview: [],
    } satisfies VistaPreviaDeExportacion);
    await fixture.whenStable();

    const texto = (ventana.textContent ?? '').replace(/\s+/g, ' ');
    // Las tres del servidor y «no quedan cruces débiles»
    expect(texto).toContain('Cumple: 4 reglas');
    expect(texto).toContain('todas las líneas llevan su cuenta, su valor y su documento');
    expect(texto).toContain('Las fechas caen en el periodo');
    expect(texto).toContain('No cumple: Falta la cuenta de la línea 2');
    // El detalle hace de nombre: no se repite detrás
    expect(texto.split('Falta la cuenta de la línea 2')).toHaveLength(2);
    expect(texto).toContain('SIN_DETALLE');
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

  it('CP-RNF070-41 sin líneas por exportar, «Generar el archivo» no responde y dice por qué, aunque no queden errores', async () => {
    const { fixture, elemento } = await abrir([], {
      ...OPCIONES,
      plantillas: [{ plantilla: 'CXC', lineas: 0, total: '0.00' }],
      erroresPendientes: 0,
    });
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    const generar = boton(ventana, 'Generar el archivo') as HTMLButtonElement;
    // Deshabilitado sin perder el foco (UXK-12)
    expect(generar.getAttribute('aria-disabled')).toBe('true');
    const motivo = ventana.querySelector(`#${generar.getAttribute('aria-describedby')}`);
    expect(motivo?.textContent?.trim()).toBe('Todo lo conciliado ya está en un archivo generado.');
  });

  it('CP-RNF070-104 el auditor consulta sin actuar: ve las validaciones y los archivos, no genera, ni descarga, ni tiene acciones (AP-417)', async () => {
    const { elemento } = await abrir([GENERADA], OPCIONES, false);

    expect(elemento.textContent).toContain('Consulta: las acciones sobre el archivo para el ERP las hace quien opera.');
    expect(elemento.querySelector('form')).toBeNull();
    expect(boton(elemento, 'Generar un archivo nuevo')).toBeUndefined();
    expect(elemento.querySelector('a[download]')).toBeNull();
    expect(elemento.querySelector('conc-acciones-de-fila')).toBeNull();
    expect(elemento.textContent).toContain('Antes de generar');
    expect(elemento.textContent).toContain(GENERADA.nombre);
  });

  it('CP-RNF070-130 la pantalla muestra primero los archivos con su siguiente paso; en la ventana va arriba lo que hay que decidir (N11)', async () => {
    const { fixture, elemento } = await abrir([GENERADA]);
    expect(Array.from(elemento.querySelectorAll('section.seccion h2')).map((h2) => h2.textContent?.trim())).toEqual(['Archivos de este corte']);
    expect(elemento.querySelector('.siguiente-paso')?.textContent).toContain('marcarlo como entregado');
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    const condiciones = Array.from(ventana.querySelectorAll('.condiciones > li'));
    expect(condiciones[0].classList).toContain('no-cumple');
    expect(condiciones[0].textContent).toContain('Decidir: 4 errores abiertos');
    expect(condiciones[0].querySelector('mat-checkbox')?.textContent).toContain('Exportar solo lo conciliado');
    expect(condiciones[0].querySelector('a')?.getAttribute('href')).toBe('/cortes/7/errores');
  });

  it('CP-RNF070-312 el aviso del archivo listo también lo marca como entregado, con su confirmación (F18)', async () => {
    const { fixture, elemento } = await abrir([GENERADA]);
    const aviso = elemento.querySelector('.archivos-listos') as HTMLElement;
    boton(aviso, 'Marcar entregado')?.click();
    await fixture.whenStable();
    expect(document.querySelector('mat-dialog-container')?.textContent).toContain('queda entregado al ERP');
  });

  it('CP-RNF070-131 si marcar entregado falla, el error se explica en la ventana, que sigue abierta (N12)', async () => {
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
    expect(document.querySelector('mat-dialog-container conc-diagnostico')?.textContent).toContain('El archivo ya no está generado.');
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
    const { fixture, http, elemento } = await abrir([], { ...OPCIONES, erroresPendientes: 0 });
    expect(elemento.querySelector('.archivos-listos')).toBeNull();
    const ventana = await abrirGenerar(elemento, () => fixture.whenStable());
    ponerFecha(ventana);
    await espera();
    http.expectOne('/api/v1/exportaciones/previsualizar').flush(VISTA_EN_ORDEN);
    await fixture.whenStable();
    ventana.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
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

describe('Exportacion: con el corte cerrado', () => {
  it('CP-RNF070-325 no se genera ni se cambia un archivo, pero se descarga (F46)', async () => {
    const { elemento } = await abrir([GENERADA], OPCIONES, true, [{ provide: CorteActual, useValue: { corte: signal({ estado: 'CERRADO', etapas: { conciliada: true } }) } }]);
    expect(elemento.textContent).toContain('Corte cerrado: solo consulta.');
    expect(boton(elemento, 'Generar un archivo nuevo')).toBeUndefined();
    expect(boton(elemento, 'Marcar entregado')).toBeUndefined();
    expect(elemento.querySelector('conc-acciones-de-fila')).toBeNull();
    expect(elemento.querySelector('.comprobantes')?.textContent).toContain('Descargar');
    expect(elemento.textContent).not.toContain('Antes de generar');
  });
});
