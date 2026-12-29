import { CorteActual } from '../corte/corte-actual';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Provider, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
import { ProgresoService } from '../../core/progreso/progreso';
import { ErrorDeConciliacion, Pagina, RastroDeError, ResumenDeErrores } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Errores } from './errores';

const RESUMEN: ResumenDeErrores = {
  pendientes: 2,
  resueltos: 0,
  porMotivo: [
    {
      motivo: 'SIN_REGISTRO',
      etiqueta: 'Sin registro contable',
      cantidad: 2,
      monto: '250.80',
      accionSugerida: 'Pida a caja el registro que falta, cargue el reporte nuevo y reprocese los pendientes',
      causas: [],
    },
  ],
};

const ABIERTO: ErrorDeConciliacion = {
  id: 5,
  transaccionId: 51,
  voucher: '004512',
  lote: '0007',
  autorizacion: 'A1B2C3',
  valorBanco: '125.40',
  valorAx: null,
  diferencia: null,
  valorParecido: null,
  diferenciaParecida: null,
  motivo: 'SIN_REGISTRO',
  causa: 'SIN_REGISTRO_AX',
  diagnostico: {
    quePaso: 'No hay cuenta por cobrar con esas llaves',
    porQue: 'Sin registro contable',
    queHacer: 'Pida a caja el registro que falta',
  },
  accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION'],
  estado: 'ABIERTO',
  corridaResolucionId: null,
  asignadoA: null,
};

const RASTRO: RastroDeError = {
  error: {
    errorId: 5,
    estado: 'ABIERTO',
    motivo: 'SIN_REGISTRO',
    etiqueta: 'Sin registro contable',
    quePaso: 'No hay cuenta por cobrar con esas llaves',
    queHacer: 'Pida a caja el registro que falta',
    abiertoAt: '2026-11-25T15:00:00Z',
    corridaId: 20,
    intentosReproceso: 0,
  },
  origen: {
    transaccionId: 51,
    archivo: { archivoId: 3, nombre: 'LIQ-SINT-01.XLS', recibidoAt: '2026-11-25T14:00:00Z', origen: 'CARGA_MANUAL' },
    entrega: { archivoId: 2, nombre: 'entrega.zip', recibidoAt: '2026-11-25T14:00:00Z', origen: 'CARGA_MANUAL' },
    fila: 12,
    liquidacion: '12387170',
    recibido: [
      { columna: 'EUNREC', campo: 'lote', valor: '0007' },
      { columna: 'EUNUVA', campo: 'voucher', valor: '004512' },
    ],
  },
  busqueda: {
    corridaId: 20,
    packVersion: '0.16.0',
    reporteAx: { archivoId: 4, nombre: 'reporte-bc.xlsx', recibidoAt: '2026-11-25T14:30:00Z', origen: 'CARGA_MANUAL' },
    niveles: [
      { nivel: 'vale-cxc', llaves: ['lote', 'voucher', 'autorizacion'], conConfirmacion: false },
      { nivel: 'vale-cxc-por-fecha', llaves: ['lote', 'voucher', 'valor_total', 'fecha_vale'], conConfirmacion: true },
    ],
  },
  comparacion: null,
  candidatas: [],
  parecidas: [
    {
      partidaId: 90,
      asiento: 'AS-SINT-00090',
      lote: '0007',
      voucher: '004512',
      autorizacion: 'A1B2C37',
      fecha: '2026-11-20',
      valor: '126.40',
      perfil: 'TARJETAS DINERS SINTETICO',
      noCoinciden: ['autorizacion', 'valor'],
      cruzadaConOtroVale: false,
    },
  ],
  historia: [
    { fecha: '2026-11-25T15:00:00Z', quien: null, accion: 'Abierto por la corrida 20', detalle: null },
    {
      fecha: '2026-11-26T10:00:00Z',
      quien: 'Analista Sintética',
      accion: 'Error marcado para investigación',
      detalle: 'Asignado a Analista Sintética',
    },
  ],
};

const PAGINA: Pagina<ErrorDeConciliacion> = {
  content: [
    ABIERTO,
    {
      ...ABIERTO,
      id: 6,
      voucher: '004513',
      estado: 'RESUELTO_MATCH',
      accionesDisponibles: [],
      corridaResolucionId: 20,
      asignadoA: { id: 3, nombre: 'Analista Sintética' },
    },
  ],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

async function abrir(
  opera: boolean,
  rastro?: string,
  resumen: ResumenDeErrores = RESUMEN,
  pagina: Pagina<ErrorDeConciliacion> = PAGINA,
  otros: Provider[] = [],
) {
  await TestBed.configureTestingModule({
    imports: [Errores],
    providers: [
      ...otros,
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      // Sin animaciones, el diálogo se cierra en el acto y entrega su resultado
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      {
        provide: Sesion,
        useValue: { tieneRol: () => opera, usuario: signal({ id: 3, nombre: 'Analista Sintética' }) },
      },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Errores);
  fixture.componentRef.setInput('corteId', '7');
  if (rastro !== undefined) {
    fixture.componentRef.setInput('rastro', rastro);
  }
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  http.expectOne('/api/v1/cortes/7/errores/resumen').flush(resumen);
  await estable();
  http.expectOne((peticion) => peticion.url === '/api/v1/cortes/7/errores').flush(pagina);
  await estable();
  return { fixture, http, estable, elemento: fixture.nativeElement as HTMLElement };
}

/** El vale de la fila, que abre su rastro (F39, AP-485). */
function rastroDe(raiz: ParentNode): HTMLButtonElement {
  return raiz.querySelector('button.abre-detalle') as HTMLButtonElement;
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('Errores', () => {
  it('CP-036-02-2 agrupa por motivo con qué hacer y muestra el diagnóstico, el estado y quién investiga', async () => {
    const { elemento, estable } = await abrir(true);

    // Los motivos como tarjetas de filtro (UXC-27)
    const motivo = elemento.querySelector('conc-tarjetas-de-grupo button') as HTMLElement;
    expect(motivo.textContent).toContain('Sin registro contable');
    expect(motivo.textContent).toContain('Pida a caja el registro que falta');
    const filas = elemento.querySelectorAll('table')[0].querySelectorAll('tbody tr');
    expect(filas[0].textContent).toContain('No hay cuenta por cobrar con esas llaves');
    expect(filas[0].textContent).toContain('Abierto');
    expect(filas[1].textContent).toContain('Resuelto: conciliado');
    expect(filas[1].textContent).toContain('Analista Sintética');
    expect(filas[1].textContent).toContain('Corrida 20');
    // Lo no disponible se ve, con su motivo, en la barra de la selección (UXS-08)
    (elemento.querySelector('tbody tr mat-checkbox input') as HTMLInputElement).click();
    await estable();
    const pendientes = elemento.querySelector('conc-barra-de-seleccion')?.textContent ?? '';
    expect(pendientes).toContain('Reclasificar a otro liquidador');
    expect(boton(elemento.querySelector('conc-barra-de-seleccion') as HTMLElement, 'Reclasificar a otro liquidador').disabled).toBe(true);
    expect(pendientes).not.toContain('Aceptar con ajuste');
    expect(pendientes).not.toContain('Corregir el voucher');
    expect(pendientes).not.toMatch(/Q-\d+/);
  });

  it('CP-RNF070-182 motivo y diagnóstico se recortan juntos dentro de su celda, que sigue siendo una celda de la tabla, en una línea (F5, AP-485)', async () => {
    const { elemento } = await abrir(true);
    const fila = elemento.querySelectorAll('table')[0].querySelector('tbody tr') as HTMLElement;
    const recortes = fila.querySelectorAll<HTMLElement>('.recortado');
    expect(recortes.length).toBe(1);
    const diagnostico = recortes[0];
    expect(diagnostico.querySelector('.motivo')?.textContent?.trim()).toBeTruthy();
    expect(diagnostico.tagName).toBe('DIV');
    expect(diagnostico.parentElement?.tagName).toBe('TD');
    expect(diagnostico.textContent).toContain('No hay cuenta por cobrar con esas llaves');
    expect(diagnostico.querySelector('br')).toBeNull();
  });

  it('CP-021-01-14 al ver los errores de un motivo, el encabezado dice su nombre y no su código (AP-271)', async () => {
    const { http, estable, elemento } = await abrir(true);

    (elemento.querySelector('conc-tarjetas-de-grupo button') as HTMLButtonElement).click();
    await estable();
    http.expectOne((peticion) => peticion.url === '/api/v1/cortes/7/errores').flush(PAGINA);
    await estable();

    const encabezado = elemento.querySelector('.titulo h2') as HTMLElement;
    expect(encabezado.textContent).toContain('Errores: Sin registro contable');
    expect(encabezado.textContent).not.toContain('SIN_REGISTRO');
  });

  it('CP-051-01-4 «Ver rastro» abre el rastro del error en el panel lateral, junto a la lista: de dónde viene, con qué se buscó, qué encontró y su historia', async () => {
    const { http, estable, elemento } = await abrir(false);

    rastroDe(elemento.querySelectorAll('tbody tr')[0]).click();
    await estable();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();

    const dialogo = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    expect(dialogo.getAttribute('role')).toBe('region');
    expect(elemento.querySelectorAll('tbody tr')[0].classList).toContain('elegida');
    expect(elemento.querySelector('.lista-con-panel')?.classList).toContain('con-panel-abierto');
    expect(dialogo.querySelector('.sobretitulo')?.textContent?.trim()).toBe('Rastro del error');
    expect(dialogo.querySelector('h2')?.textContent).toMatch(/^(Vale \S+ · )?Sin registro contable$/);
    expect(dialogo.textContent).toContain('LIQ-SINT-01.XLS');
    expect(dialogo.textContent).toContain('EUNREC');
    expect(dialogo.textContent).toContain('lote, número de vale y autorización (concilia solo)');
    expect(dialogo.textContent).toContain('Cuentas por cobrar parecidas');
    expect(dialogo.textContent).toContain('autorización y valor');
    expect(dialogo.textContent).toContain('El motor · Abierto por la corrida 20');
    expect(dialogo.textContent).toContain('Asignado a Analista Sintética');

    (dialogo.querySelector('button[aria-label="Cerrar el rastro"]') as HTMLButtonElement).click();
    await estable();
    expect(elemento.querySelector('conc-panel-lateral aside')).toBeNull();
    expect(elemento.querySelector('.elegida')).toBeNull();
  });

  it('CP-036-02-6 la tarjeta desglosa las causas, y el rastro de un vale distinto pone el liquidador y el ERP en una tabla con lo que no coincide resaltado (AP-405)', async () => {
    const quePaso = 'El ERP tiene el vale y la autorización intercambiados en el asiento AS-SINT-00091: vale 700123, autorización 4512.';
    const queHacer = 'En el ERP, en el asiento AS-SINT-00091, ponga vale 4512 y autorización 700123';
    const { http, estable, elemento } = await abrir(
      false,
      undefined,
      {
        ...RESUMEN,
        porMotivo: [
          {
            ...RESUMEN.porMotivo[0],
            causas: [
              { causa: 'VALE_DISTINTO', etiqueta: 'Vale distinto en el ERP', cantidad: 2 },
              { causa: 'SIN_REGISTRO_AX', etiqueta: 'Sin registro en el ERP', cantidad: 6 },
            ],
          },
        ],
      },
      {
        ...PAGINA,
        content: [
          { ...ABIERTO, causa: 'VALE_DISTINTO', diagnostico: { quePaso, porQue: 'Vale distinto en el ERP', queHacer } },
        ],
      },
    );

    const causas = Array.from(elemento.querySelectorAll('.causas li:not(.nombre-del-motivo)')).map((causa) => causa.textContent?.trim());
    expect(causas).toEqual(['2 Vale distinto en el ERP', '6 Sin registro en el ERP']);
    const fila = elemento.querySelector('tbody tr') as HTMLElement;
    expect(fila.textContent).toContain('Vale distinto en el ERP');
    expect(fila.textContent).toContain(quePaso);

    rastroDe(fila).click();
    await estable();
    http.expectOne('/api/v1/errores/5/rastro').flush({
      ...RASTRO,
      error: { ...RASTRO.error, etiqueta: 'Vale distinto en el ERP', quePaso, queHacer },
      comparacion: {
        causa: 'VALE_DISTINTO',
        vale: { lote: '7', voucher: '4512', autorizacion: '700123', fecha: '2026-11-20', valor: '125.40' },
        cuentas: [
          {
            ...RASTRO.parecidas[0],
            partidaId: 91,
            asiento: 'AS-SINT-00091',
            lote: '7',
            voucher: '700123',
            autorizacion: '4512',
            valor: '125.40',
            noCoinciden: ['voucher', 'autorizacion'],
          },
        ],
      },
      parecidas: [],
    } satisfies RastroDeError);
    await estable();

    const panel = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    expect(panel.querySelector('section h3')?.textContent).toBe('Lo que dice el liquidador y lo que dice el ERP');
    const encabezados = Array.from(panel.querySelectorAll('.comparacion thead th')).map((th) => th.textContent?.trim());
    expect(encabezados).toEqual(['Dato', 'Liquidador', 'ERP AS-SINT-00091']);
    const filas = Array.from(panel.querySelectorAll('.comparacion tbody tr'));
    expect(filas.map((dato) => dato.querySelector('th')?.textContent)).toEqual([
      'Lote',
      'Vale',
      'Autorización',
      'Valor',
      'Fecha',
    ]);
    expect(filas[1].querySelectorAll('td')[0].textContent).toBe('4512');
    expect(filas[1].querySelectorAll('td')[1].textContent).toContain('700123');
    expect(filas.map((dato) => dato.querySelector('.no-coincide') !== null)).toEqual([false, true, true, false, false]);
    expect(panel.textContent).toContain(queHacer);
    expect(panel.textContent).toContain('La más parecida está arriba');
  });

  it('CP-051-01-8 cada error lleva al detalle de su voucher, y desde «Ir al error» del voucher se abre su rastro', async () => {
    const { http, estable, elemento } = await abrir(false, '5');

    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    const dialogo = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    expect(dialogo.querySelector('.sobretitulo')?.textContent?.trim()).toBe('Rastro del error');
    expect(dialogo.querySelector('h2')?.textContent).toMatch(/^(Vale \S+ · )?Sin registro contable$/);

    const enlace = Array.from(elemento.querySelectorAll<HTMLAnchorElement>('tbody tr a')).find((candidato) =>
      candidato.textContent?.includes('Ver vale'),
    ) as HTMLAnchorElement;
    expect(enlace.getAttribute('href')).toBe('/cortes/7/vales/51');
  });

  it('CP-037-03-2 descartar pide la justificación y aplica la acción a los elegidos', async () => {
    const { http, estable, elemento } = await abrir(true);

    (elemento.querySelector('tbody tr mat-checkbox input') as HTMLInputElement).click();
    await estable();
    boton(elemento, 'Descartar').click();
    await estable();

    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const justificacion = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    justificacion.value = 'Vale de prueba';
    justificacion.dispatchEvent(new Event('input'));
    boton(dialogo, 'Descartar').click();
    await estable();

    const peticion = http.expectOne('/api/v1/errores/acciones');
    expect(peticion.request.body).toEqual({
      errorIds: [5],
      accion: 'DESCARTAR',
      parametros: { justificacion: 'Vale de prueba' },
    });
    peticion.flush({ aplicados: [{ errorId: 5, estado: 'DESCARTADO' }], rechazados: [] });
    // Con el diálogo común, la llamada se hace dentro del diálogo: la recarga llega una vuelta después
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    http.expectOne('/api/v1/cortes/7/errores/resumen').flush({ ...RESUMEN, pendientes: 1, resueltos: 1 });
    await estable();
    http.expectOne((otra) => otra.url === '/api/v1/cortes/7/errores').flush(PAGINA);
    await estable();
    // El resultado del lote (UXC-29)
    expect(elemento.querySelector('conc-resultado-de-lote')?.textContent).toContain('Errores descartados: 1');
  });

  it('CP-038-01-2 reprocesar confirma el alcance, lanza el reproceso y muestra su avance', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Reprocesar pendientes').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('los 2 errores pendientes');
    boton(dialogo, 'Reprocesar').click();
    await estable();

    http.expectOne('/api/v1/cortes/7/reproceso').flush({ corridaId: 20, tipo: 'REPROCESO_ERRORES', alcance: 2 });
    await estable();
    http.expectOne('/api/v1/corridas/20/progreso').flush({
      corridaId: 20,
      estado: 'EN_EJECUCION',
      paso: 'CRUZAR',
      pasoEtiqueta: 'Cruzar con las cuentas por cobrar',
      procesados: 1,
      total: 2,
      porcentaje: 50,
      etaSegundos: 1,
      iniciadaAt: '2026-12-01T10:05:00-05:00',
      actualizadoAt: '2026-12-01T10:05:01-05:00',
      error: null,
      enCola: false,
      posicionEnCola: null,
      corriendo: null,
    });
    await estable();

    expect(elemento.querySelector('[aria-labelledby="titulo-reproceso"]')?.textContent).toContain(
      'Cruzar con las cuentas por cobrar: 1 de 2 · 50 %',
    );
  });

  it('CP-038-01-3 si el reproceso espera su turno, dice su posición y cuántas corren, sin barra (AP-391)', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Reprocesar pendientes').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('los 2 errores pendientes');
    boton(dialogo, 'Reprocesar').click();
    await estable();

    http.expectOne('/api/v1/cortes/7/reproceso').flush({ corridaId: 20, tipo: 'REPROCESO_ERRORES', alcance: 2 });
    await estable();
    http.expectOne('/api/v1/corridas/20/progreso').flush({
      corridaId: 20,
      estado: 'EN_EJECUCION',
      paso: 'PREPARAR',
      pasoEtiqueta: 'Preparar',
      procesados: 0,
      total: 0,
      porcentaje: 0,
      etaSegundos: null,
      iniciadaAt: '2026-12-01T10:05:00-05:00',
      actualizadoAt: '2026-12-01T10:05:01-05:00',
      error: null,
      enCola: true,
      posicionEnCola: 1,
      corriendo: 1,
    });
    await estable();

    const seccion = elemento.querySelector('[aria-labelledby="titulo-reproceso"]') as HTMLElement;
    expect(seccion.textContent).toContain('En cola: posición 1. Corre 1 corrida.');
    expect(seccion.querySelector('mat-progress-bar')).toBeNull();
  });

  it('CP-039-02-4 derivar a sobrante no aparece si algún elegido no pasa la verificación', async () => {
    const { estable, elemento } = await abrir(true);
    expect(boton(elemento, 'Derivar a sobrante')).toBeUndefined();

    (elemento.querySelector('tbody tr mat-checkbox input') as HTMLInputElement).click();
    await estable();
    expect(boton(elemento, 'Derivar a sobrante')).toBeUndefined();
  });

  it('CP-037-02-2 una partida en varias líneas se concilia desde su fila, con la justificación obligatoria (AP-364)', async () => {
    const { fixture, http, estable, elemento } = await abrir(true);
    http.expectNone('/api/v1/errores/acciones');
    expect(elemento.textContent).not.toContain('Conciliar con sus líneas');
    (fixture.componentInstance as unknown as { pagina: { set(valor: unknown): void } }).pagina.set({
      ...PAGINA,
      content: [
        {
          ...ABIERTO,
          motivo: 'PARTIDA_EN_VARIAS_LINEAS',
          valorAx: '125.40',
          diferencia: '0.00',
          accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION', 'CONCILIAR_VARIAS_LINEAS'],
        },
      ],
    });
    await estable();

    boton(elemento, 'Conciliar con sus líneas').click();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    // El paso se abre dentro del rastro, sin una ventana encima (M07)
    expect(document.querySelector('mat-dialog-container')).toBeNull();
    const dialogo = elemento.querySelector('conc-paso-de-decision') as HTMLElement;
    boton(dialogo, 'Conciliar con sus líneas').click();
    await estable();
    http.expectNone('/api/v1/errores/acciones');
    expect(dialogo.textContent).toContain('Escriba por qué son el mismo cobro: es obligatorio.');

    const justificacion = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    justificacion.value = 'Caja lo registró en dos líneas';
    justificacion.dispatchEvent(new Event('input'));
    boton(dialogo, 'Conciliar con sus líneas').click();
    await estable();

    const peticion = http.expectOne('/api/v1/errores/acciones');
    expect(peticion.request.body).toEqual({
      errorIds: [5],
      accion: 'CONCILIAR_VARIAS_LINEAS',
      parametros: { justificacion: 'Caja lo registró en dos líneas' },
    });
  });

  it('CP-037-02-4 una diferencia de valor se acepta desde su fila: pide elegir el importe al ERP y la justificación (AP-367)', async () => {
    const { fixture, http, estable, elemento } = await abrir(true);
    http.expectNone('/api/v1/errores/acciones');
    expect(elemento.textContent).not.toContain('Aceptar la diferencia');
    (fixture.componentInstance as unknown as { pagina: { set(valor: unknown): void } }).pagina.set({
      ...PAGINA,
      content: [
        {
          ...ABIERTO,
          motivo: 'DIF_VALOR_CENTAVOS',
          valorAx: '125.41',
          diferencia: '-0.01',
          accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION', 'ACEPTAR_AJUSTE'],
        },
      ],
    });
    await estable();

    boton(elemento, 'Aceptar la diferencia').click();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    // El paso se abre dentro del rastro, sin una ventana encima (M07)
    expect(document.querySelector('mat-dialog-container')).toBeNull();
    const dialogo = elemento.querySelector('conc-paso-de-decision') as HTMLElement;
    expect(dialogo.textContent).toContain('¿Qué importe va al archivo del ERP?');
    const justificacion = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    justificacion.value = 'Redondeo de caja';
    justificacion.dispatchEvent(new Event('input'));
    boton(dialogo, 'Aceptar la diferencia').click();
    await estable();
    http.expectNone('/api/v1/errores/acciones');
    expect(dialogo.textContent).toContain('Elija qué importe va al ERP: es obligatorio.');

    (dialogo.querySelector('mat-radio-button[value="CXC"] input') as HTMLInputElement).click();
    await estable();
    boton(dialogo, 'Aceptar la diferencia').click();
    await estable();

    const peticion = http.expectOne('/api/v1/errores/acciones');
    expect(peticion.request.body).toEqual({
      errorIds: [5],
      accion: 'ACEPTAR_AJUSTE',
      parametros: { justificacion: 'Redondeo de caja', importeAlErp: 'CXC' },
    });
  });

  it('CP-039-02-5 con un error derivable, derivar a sobrante confirma y aplica la acción', async () => {
    const { fixture, http, estable, elemento } = await abrir(true);
    http.expectNone('/api/v1/errores/acciones');
    (fixture.componentInstance as unknown as { pagina: { set(valor: unknown): void } }).pagina.set({
      ...PAGINA,
      content: [{ ...ABIERTO, accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION', 'DERIVAR_SOBRANTE'] }],
    });
    await estable();

    (elemento.querySelector('tbody tr mat-checkbox input') as HTMLInputElement).click();
    await estable();
    boton(elemento, 'Derivar a sobrante').click();
    await estable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Derivar').click();
    await estable();

    const peticion = http.expectOne('/api/v1/errores/acciones');
    expect(peticion.request.body).toEqual({ errorIds: [5], accion: 'DERIVAR_SOBRANTE', parametros: {} });
  });

  it('CP-058-01-5 un rol que solo consulta no ve la selección ni las acciones', async () => {
    const { elemento } = await abrir(false);

    expect(elemento.querySelector('mat-checkbox')).toBeNull();
    expect(boton(elemento, 'Reprocesar pendientes')).toBeUndefined();
  });

  it('CP-RNF070-35 un corte sin errores lo dice como un éxito, con «Ir al archivo para el ERP», y no muestra una lista vacía con filtros', async () => {
    const vacia: Pagina<ErrorDeConciliacion> = { content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 };
    const { elemento } = await abrir(true, undefined, { pendientes: 0, resueltos: 0, porMotivo: [] }, vacia);

    const vacio = elemento.querySelector('conc-estado-vacio') as HTMLElement;
    expect(vacio.querySelector('.titulo')?.textContent).toBe('No hay errores pendientes en este corte');
    expect(vacio.querySelector('.ico--exito')).not.toBeNull();
    expect(vacio.querySelector('a')?.getAttribute('href')).toBe('/cortes/7/erp');
    expect(elemento.textContent).not.toContain('filtros');
    expect(elemento.querySelector('#titulo-lista')).toBeNull();
  });

  it('CP-RNF070-35 un filtro sin resultados dice cuáles están activos y «Limpiar filtros» vuelve a pedir la lista sin ellos', async () => {
    const { fixture, http, estable, elemento } = await abrir(true);
    (fixture.componentInstance as unknown as { estado: FormControl<string> }).estado.setValue('DESCARTADO');
    http
      .expectOne((otra) => otra.url === '/api/v1/cortes/7/errores' && otra.params.get('estado') === 'DESCARTADO')
      .flush({ content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 });
    await estable();

    const vacio = elemento.querySelector('#titulo-lista')?.closest('section')?.querySelector('conc-estado-vacio') as HTMLElement;
    expect(vacio.querySelector('.titulo')?.textContent).toBe('Ningún error coincide con los filtros');
    expect(vacio.querySelector('.detalle')?.textContent).toBe('Estado «Descartado»');
    boton(vacio, 'Limpiar filtros').click();
    const sinFiltro = http.expectOne((otra) => otra.url === '/api/v1/cortes/7/errores');
    expect(sinFiltro.request.params.has('estado')).toBe(false);
  });

  it('CP-RNF070-41 sin pendientes, «Reprocesar pendientes» se deshabilita y dice por qué', async () => {
    const vacia: Pagina<ErrorDeConciliacion> = { content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 };
    const { elemento } = await abrir(true, undefined, { pendientes: 0, resueltos: 3, porMotivo: [] }, vacia);

    const reprocesar = boton(elemento, 'Reprocesar pendientes');
    // Conserva el foco: deshabilitado con aria-disabled (UXK-12)
    expect(reprocesar.getAttribute('aria-disabled')).toBe('true');
    const motivo = elemento.querySelector(`#${reprocesar.getAttribute('aria-describedby')}`);
    expect(motivo?.textContent).toBe('No hay errores pendientes que reprocesar.');
  });
});

describe('Errores: el rediseño (UXS-08; incremento 5a)', () => {
  afterEach(() => TestBed.inject(ProgresoService).detener(20));

  it('CP-RNF070-116 si el reproceso falla, su aviso lo explica y ofrece volver a reprocesar', async () => {
    const { http, estable, elemento } = await abrir(true);
    boton(elemento, 'Reprocesar pendientes').click();
    await estable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Reprocesar').click();
    await estable();
    http.expectOne('/api/v1/cortes/7/reproceso').flush({ corridaId: 20, tipo: 'REPROCESO_ERRORES', alcance: 2 });
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(elemento.querySelector('#titulo-reproceso')?.textContent).toContain('Reprocesando 2 errores');
    http.expectOne('/api/v1/corridas/20/progreso').flush({
      corridaId: 20,
      estado: 'FALLIDA',
      paso: 'CRUZAR',
      pasoEtiqueta: 'Cruzar con las cuentas por cobrar',
      procesados: 1,
      total: 2,
      porcentaje: 50,
      etaSegundos: null,
      iniciadaAt: '2026-12-01T10:05:00-05:00',
      actualizadoAt: '2026-12-01T10:05:01-05:00',
      error: 'tiempo agotado',
      enCola: false,
      posicionEnCola: null,
      corriendo: null,
    });
    await estable();
    http.expectOne('/api/v1/cortes/7/errores/resumen').flush(RESUMEN);
    await estable();
    http.expectOne((otra) => otra.url === '/api/v1/cortes/7/errores').flush(PAGINA);
    await estable();

    const aviso = elemento.querySelector('conc-alerta [role="alert"]') as HTMLElement;
    expect(aviso.textContent).toContain('El reproceso falló');
    expect(aviso.textContent).toContain('En el paso «Cruzar con las cuentas por cobrar»: tiempo agotado');
    expect(boton(aviso, 'Volver a reprocesar')).toBeDefined();
  });

  it('CP-RNF070-215 el rastro lleva al pie «Ver vale» y las acciones de su fila, que hacen lo mismo que en la fila (F15, AP-476; N12)', async () => {
    const { http, estable, elemento } = await abrir(true);

    rastroDe(elemento.querySelectorAll('tbody tr')[0]).click();
    await estable();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    const pie = elemento.querySelector('conc-panel-lateral footer.pie') as HTMLElement;
    const vale = pie.querySelector('a') as HTMLAnchorElement;
    expect(vale.textContent?.trim()).toBe('Ver vale');
    expect(vale.getAttribute('href')).toBe('/cortes/7/vales/51');
    const textos = Array.from(pie.querySelectorAll('button')).map((uno) => uno.textContent?.trim());
    expect(textos).toEqual(['Tomar']);

    boton(pie, 'Tomar').click();
    http.expectOne('/api/v1/errores/5').flush(
      { title: 'Conflicto', quePaso: 'Otra persona ya tomó este error.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(elemento.querySelector('conc-panel-lateral conc-diagnostico')?.textContent).toContain('Otra persona ya tomó este error.');
  });

  it('CP-RNF070-221 con «Conciliar con sus líneas» y «Aceptar la diferencia» a la vez, el pie lleva una sola acción rellena, la última', async () => {
    const { http, estable, elemento } = await abrir(true, undefined, RESUMEN, {
      ...PAGINA,
      content: [{ ...ABIERTO, accionesDisponibles: ['MARCAR_INVESTIGACION', 'CONCILIAR_VARIAS_LINEAS', 'ACEPTAR_AJUSTE'] }],
    });

    rastroDe(elemento.querySelectorAll('tbody tr')[0]).click();
    await estable();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    const pie = elemento.querySelector('conc-panel-lateral footer.pie') as HTMLElement;
    const botones = Array.from(pie.querySelectorAll('button'));
    expect(botones.map((uno) => uno.textContent?.trim())).toEqual(['Tomar', 'Conciliar con sus líneas', 'Aceptar la diferencia']);
    expect(botones.filter((uno) => uno.classList.contains('mat-mdc-unelevated-button')).map((uno) => uno.textContent?.trim())).toEqual([
      'Aceptar la diferencia',
    ]);
  });

  it('CP-RNF070-217 sin permiso para operar, el pie del rastro solo lleva «Ver vale»', async () => {
    const { http, estable, elemento } = await abrir(false);

    rastroDe(elemento.querySelectorAll('tbody tr')[0]).click();
    await estable();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    const pie = elemento.querySelector('conc-panel-lateral footer.pie') as HTMLElement;
    expect(pie.querySelectorAll('button').length).toBe(0);
    expect(pie.querySelector('a')?.textContent?.trim()).toBe('Ver vale');
  });

  it('CP-RNF070-117 si tomar un error falla, se explica junto a su fila', async () => {
    const { http, estable, elemento } = await abrir(true);
    const fila = elemento.querySelector('tbody tr[data-error="5"]') as HTMLElement;
    boton(fila, 'Tomar').click();
    http.expectOne('/api/v1/errores/5').flush(
      { title: 'Conflicto', quePaso: 'Otra persona ya tomó este error.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();

    const error = elemento.querySelector('tbody tr.error-de-fila') as HTMLElement;
    expect(error.textContent).toContain('Otra persona ya tomó este error.');
    expect(error.previousElementSibling?.getAttribute('data-error')).toBe('5');
  });

  it('CP-RNF070-239 cada fila deja a la vista una sola acción, la que resuelve, y las demás van en «Más acciones» con «Ver vale» (UXI-08; AP-489)', async () => {
    const { fixture, estable, elemento } = await abrir(true);
    (fixture.componentInstance as unknown as { pagina: { set(valor: unknown): void } }).pagina.set({
      ...PAGINA,
      content: [{ ...ABIERTO, accionesDisponibles: ['DESCARTAR', 'MARCAR_INVESTIGACION', 'CONCILIAR_VARIAS_LINEAS', 'ACEPTAR_AJUSTE'] }],
    });
    await estable();
    const celda = elemento.querySelector('tbody td.acciones') as HTMLElement;
    const botones = Array.from(celda.querySelectorAll('button'));
    expect(botones.length).toBe(2);
    expect(botones[0].textContent?.trim()).toBe('Aceptar la diferencia');
    // El nombre empieza por el texto visible (UXQ-02) y dice de qué vale es
    expect(botones[0].getAttribute('aria-label')).toMatch(/^Aceptar la diferencia: vale /);
    expect(botones[1].getAttribute('aria-label')).toMatch(/^Más acciones del vale /);

    botones[1].click();
    await estable();
    const opciones = document.querySelectorAll('.mat-mdc-menu-item, conc-hoja-de-acciones .lista button');
    expect(Array.from(opciones).map((opcion) => opcion.textContent?.trim())).toEqual(['Conciliar con sus líneas', 'Tomar', 'Ver vale']);
  });

  it('CP-RNF070-240 el motivo y el estado se ven como filtros aplicados y se quitan uno a uno (UXI-08; UXC-06)', async () => {
    const { fixture, http, estable, elemento } = await abrir(true);
    const errores = (otra: { url: string }) => otra.url === '/api/v1/cortes/7/errores';
    (elemento.querySelector('conc-tarjetas-de-grupo button') as HTMLButtonElement).click();
    http.expectOne(errores).flush(PAGINA);
    await estable();
    (fixture.componentInstance as unknown as { estado: FormControl<string> }).estado.setValue('ABIERTO');
    http.expectOne(errores).flush(PAGINA);
    await estable();
    const chips = () => Array.from(elemento.querySelectorAll<HTMLButtonElement>('conc-filtros .aplicado'));
    expect(chips().map((chip) => chip.textContent?.trim())).toEqual([expect.stringMatching(/^Motivo: /), expect.stringMatching(/^Estado: /)]);

    chips()[0].click();
    const sinMotivo = http.expectOne(errores);
    expect(sinMotivo.request.params.has('motivo')).toBe(false);
    expect(sinMotivo.request.params.get('estado')).toBe('ABIERTO');
    sinMotivo.flush(PAGINA);
    await estable();
    expect(chips().length).toBe(1);
  });

  it('CP-RNF070-118 el motivo elegido va a la dirección (UXD-24)', async () => {
    const { http, estable, elemento } = await abrir(true);
    (elemento.querySelector('conc-tarjetas-de-grupo button') as HTMLButtonElement).click();
    await estable();
    http.expectOne((otra) => otra.url === '/api/v1/cortes/7/errores' && otra.params.get('motivo') === 'SIN_REGISTRO').flush(PAGINA);
    await estable();
    expect(TestBed.inject(Router).url).toContain('motivo=SIN_REGISTRO');
  });

  it('CP-RNF070-202 la lista carga aparte: su esqueleto mientras llega; si falla, su error con «Volver a intentar», que pide solo la lista (F4 y F3, AP-476)', async () => {
    await TestBed.configureTestingModule({
      imports: [Errores],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Sesion, useValue: { tieneRol: () => true, usuario: signal({ id: 3, nombre: 'Analista Sintética' }) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Errores);
    fixture.componentRef.setInput('corteId', '7');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const estable = async (): Promise<void> => {
      await fixture.whenStable();
      fixture.detectChanges();
    };
    const elemento = fixture.nativeElement as HTMLElement;
    const lista = (peticion: { url: string }) => peticion.url === '/api/v1/cortes/7/errores';

    http.expectOne('/api/v1/cortes/7/errores/resumen').flush(RESUMEN);
    await estable();
    expect(elemento.querySelector('#titulo-lista')?.textContent).toContain('Todos los errores');
    expect(elemento.querySelector('section.lista conc-cargando')).not.toBeNull();

    http.expectOne(lista).flush('<html>Bad Gateway</html>', { status: 502, statusText: 'Bad Gateway' });
    await estable();
    expect(elemento.querySelector('section.lista conc-cargando')).toBeNull();
    const fallo = elemento.querySelector('section.lista conc-diagnostico') as HTMLElement;
    expect(fallo.textContent).toContain('El servidor no pudo responder.');
    expect(fallo.textContent).not.toContain('502.');

    boton(fallo, 'Volver a intentar').click();
    await estable();
    http.expectNone('/api/v1/cortes/7/errores/resumen');
    http.expectOne(lista).flush(PAGINA);
    await estable();
    expect(elemento.querySelector('section.lista table')).not.toBeNull();
    expect(elemento.querySelector('conc-diagnostico')).toBeNull();
  });
});

describe('Errores: decidir dentro del rastro (M07 y M08)', () => {
  const CON_DIFERENCIA: ErrorDeConciliacion = {
    ...ABIERTO,
    valorAx: '125.41',
    diferencia: '-0.01',
    accionesDisponibles: ['MARCAR_INVESTIGACION', 'ACEPTAR_AJUSTE'],
  };
  const LISTA: Pagina<ErrorDeConciliacion> = { ...PAGINA, content: [CON_DIFERENCIA, { ...ABIERTO, id: 6, voucher: '004513' }] };

  async function conElPaso() {
    const pantalla = await abrir(true, undefined, RESUMEN, LISTA);
    const { http, estable, elemento } = pantalla;
    boton(elemento, 'Aceptar la diferencia').click();
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await estable();
    return { ...pantalla, paso: () => elemento.querySelector('conc-paso-de-decision') as HTMLElement };
  }

  function llenar(paso: HTMLElement): HTMLTextAreaElement {
    (paso.querySelector('mat-radio-button[value="VALE"] input') as HTMLInputElement).click();
    const texto = paso.querySelector('textarea') as HTMLTextAreaElement;
    texto.value = 'Redondeo de caja';
    texto.dispatchEvent(new Event('input'));
    return texto;
  }

  const RESPUESTAS_QUE_FALLAN = [
    {
      caso: 'lo rechaza con un 200',
      cuerpo: { aplicados: [], rechazados: [{ errorId: 5, quePaso: 'El error ya no está abierto', porQue: 'Otra persona lo trató' }] },
      opciones: {},
      texto: 'El error ya no está abierto',
    },
    {
      caso: 'responde 409',
      cuerpo: { title: 'Conflicto', quePaso: 'Otra persona cambió este error.' },
      opciones: { status: 409, statusText: 'Conflicto' },
      texto: 'Otra persona cambió este error.',
    },
    { caso: 'responde 500', cuerpo: null, opciones: { status: 500, statusText: 'Error' }, texto: '' },
  ];
  for (const { caso, cuerpo, opciones, texto } of RESPUESTAS_QUE_FALLAN) {
    it(`CP-RNF070-268 si el servidor ${caso}, se explica dentro del paso y lo escrito se conserva`, async () => {
      const { http, estable, elemento, paso } = await conElPaso();
      llenar(paso());
      boton(paso(), 'Aceptar la diferencia').click();
      await estable();
      http.expectOne('/api/v1/errores/acciones').flush(cuerpo, opciones);
      await new Promise((listo) => setTimeout(listo, 0));
      await estable();

      expect(paso().querySelector('conc-diagnostico')?.textContent).toContain(texto);
      expect(paso().querySelector('textarea')?.value).toBe('Redondeo de caja');
      expect(boton(paso(), 'Aceptar la diferencia').getAttribute('aria-disabled')).not.toBe('true');
      expect(elemento.querySelector('tr.error-de-fila')).toBeNull();
    });
  }

  it('CP-RNF070-269 un doble clic no envía dos veces y, mientras guarda, no se sale del paso', async () => {
    const { http, estable, elemento, paso } = await conElPaso();
    llenar(paso());
    const decidir = boton(paso(), 'Aceptar la diferencia');
    decidir.click();
    decidir.click();
    await estable();
    expect(boton(paso(), 'Guardando…').getAttribute('aria-disabled')).toBe('true');
    (elemento.querySelector('[aria-label="Cerrar el rastro"]') as HTMLButtonElement).click();
    await estable();
    expect(paso()).not.toBeNull();
    http.expectOne('/api/v1/errores/acciones');
  });

  it('CP-RNF070-270 al decidir, el rastro dice qué se hizo, se pone al día y ofrece el siguiente error', async () => {
    const { http, estable, elemento, paso } = await conElPaso();
    llenar(paso());
    boton(paso(), 'Aceptar la diferencia').click();
    await estable();
    http.expectOne('/api/v1/errores/acciones').flush({ aplicados: [{ errorId: 5, estado: 'RESUELTO_MATCH' }], rechazados: [] });
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne('/api/v1/cortes/7/errores/resumen').flush(RESUMEN);
    await estable();
    // El decidido ya no está en la lista: el siguiente es el que ocupa su lugar
    http.expectOne((otra) => otra.url === '/api/v1/cortes/7/errores').flush({ ...LISTA, content: [LISTA.content[1]] });
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne('/api/v1/errores/5/rastro').flush(RASTRO);
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();

    expect(paso()).toBeNull();
    const panel = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    expect(panel.querySelector('conc-alerta [role="status"]')?.textContent).toContain('Diferencia aceptada');
    const siguiente = boton(panel, 'Siguiente error: vale 004513');
    expect(document.activeElement).toBe(siguiente);
    siguiente.click();
    http.expectOne('/api/v1/errores/6/rastro').flush(RASTRO);
  });

  it('CP-RNF070-271 con un texto escrito, Esc avisa y no cierra; sin él, deja el paso y el panel sigue', async () => {
    const { estable, paso, elemento } = await conElPaso();
    const texto = llenar(paso());
    const esc = () => texto.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
    esc();
    await estable();
    expect(paso().textContent).toContain('Tiene un texto escrito. Si sale, se pierde.');
    boton(paso(), 'Seguir escribiendo').click();
    await estable();
    expect(texto.value).toBe('Redondeo de caja');

    texto.value = '';
    texto.dispatchEvent(new Event('input'));
    esc();
    await estable();
    expect(paso()).toBeNull();
    expect(elemento.querySelector('conc-panel-lateral aside')).not.toBeNull();
  });

  it('CP-RNF070-272 cambiar de pantalla con un texto escrito pregunta dentro del paso', async () => {
    const { fixture, estable, paso } = await conElPaso();
    expect(fixture.componentInstance.puedeSalir()).toBe(true);
    llenar(paso());
    const quedarse = fixture.componentInstance.puedeSalir();
    await estable();
    boton(paso(), 'Seguir escribiendo').click();
    expect(await quedarse).toBe(false);
    await estable();
    const salir = fixture.componentInstance.puedeSalir();
    await estable();
    boton(paso(), 'Descartar y salir').click();
    expect(await salir).toBe(true);
  });
});

describe('Errores: con el corte cerrado', () => {
  it('CP-RNF070-323 los errores solo se consultan: sin casillas ni acciones, con su aviso y su rastro (F46)', async () => {
    const { elemento } = await abrir(true, undefined, RESUMEN, PAGINA, [{ provide: CorteActual, useValue: { corte: signal({ estado: 'CERRADO', etapas: { conciliada: true } }) } }]);
    expect(elemento.textContent).toContain('Corte cerrado: solo consulta.');
    expect(boton(elemento, 'Reprocesar pendientes')).toBeUndefined();
    expect(elemento.querySelector('tbody input')).toBeNull();
    expect(rastroDe(elemento)).not.toBeNull();
    expect(Array.from(elemento.querySelectorAll('tbody .acciones')).every((celda) => celda.textContent?.trim() === 'Ver vale')).toBe(true);
  });

  it('CP-RNF070-334 la diferencia con un registro parecido del ERP se muestra y se dice que es parecido (F50)', async () => {
    const { elemento } = await abrir(false, undefined, RESUMEN, {
      ...PAGINA,
      content: [
        { ...ABIERTO, causa: 'VALOR_DISTINTO', valorParecido: '129.90', diferenciaParecida: '-4.50' },
        { ...ABIERTO, id: 6, causa: null, motivo: 'DIF_VALOR_CENTAVOS', valorAx: '125.30', diferencia: '0.10' },
      ],
    });
    const [parecido, candidata] = Array.from(elemento.querySelectorAll('tbody tr'));
    expect(parecido.querySelector('.parecido')?.textContent).toBe('parecido');
    expect(parecido.querySelector('.parecido')?.parentElement?.textContent).toContain('4,50');
    expect(candidata.querySelector('.parecido')).toBeNull();
    expect(candidata.textContent).toContain('0,10');
  });
});
