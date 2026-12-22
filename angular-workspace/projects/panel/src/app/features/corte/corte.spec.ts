import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Banco, Corrida, CorteDetalle, Progreso } from '../../core/api/contrato';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { Sesion } from '../../core/sesion/sesion';
import { Corte } from './corte';

const DINERS: Banco = { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] };

const CORTE: CorteDetalle = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-25',
  fechaHasta: '2026-12-01',
  valesDesde: '2026-11-26',
  valesHasta: '2026-11-30',
  estado: 'ABIERTO',
  estadoCorte: 'ABIERTO',
  transitoria: null,
  numeroDiarioAx: [],
  liquidaciones: [{ numeroLiquidacion: '000123', fechaCorte: '2026-11-30' }],
  checklistCierre: {
    erroresAbiertos: 5,
    montoErroresAbiertos: '2500.00',
    debilesPendientes: 0,
    sobrantesSinExportar: 0,
    exportacionesContabilizadas: false,
    transitoriaCero: null,
    valesEsperandoBanco: 0,
  },
  etapas: { preparada: true, bancoListo: true, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 0, conciliada: true, valesEsperandoBanco: 0 },
  corridas: [
    {
      id: 12,
      bancoId: 1,
      corteId: 7,
      tipo: 'CONCILIACION',
      estado: 'COMPLETADA',
      iniciadaAt: '2026-12-01T10:00:00-05:00',
      finalizadaAt: '2026-12-01T10:00:20-05:00',
      cuadra: true,
      pctCruce: '73.68',
    },
  ],
  archivosRechazados: [],
};

const CORRIDA_12: Corrida = {
  id: 12,
  tipo: 'CONCILIACION',
  estado: 'COMPLETADA',
  packVersion: '0.12.0',
  gitCommit: 'abc1234',
  iniciadaAt: '2026-12-01T10:00:00-05:00',
  finalizadaAt: '2026-12-01T10:00:20-05:00',
  resultados: {
    conciliadas: 14,
    pendientesLegitimas: 0,
    erroresAbiertos: 5,
    sobrantes: 0,
    excluidos: 0,
    rechazadas: 0,
    propuestasDebiles: 0,
    esperandoBanco: 0,
    totalRegistros: 19,
    totalMonto: '9876.54',
    diferencia: { conteo: 0, monto: '0.00' },
    avisos: [],
    ecuacionOk: true,
  },
  montos: {
    conciliadas: '7376.54',
    pendientesLegitimas: '0.00',
    erroresAbiertos: '2500.00',
    sobrantes: '0.00',
    excluidos: '0.00',
    rechazadas: '0.00',
    propuestasDebiles: '0.00',
    esperandoBanco: '0.00',
  },
  pctCruce: '73.68',
  desglose: { comision: '0.00', iva: '0.00', renta: '0.00' },
  insumos: [],
};

async function abrir(corte: CorteDetalle = CORTE) {
  const descargar = vi.fn().mockResolvedValue(undefined);
  await TestBed.configureTestingModule({
    imports: [Corte],
    providers: [
      provideRouter(RUTAS),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { tieneRol: () => true } },
      { provide: DescargaArchivoService, useValue: { descargar } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Corte);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([DINERS]);
  await fixture.whenStable();
  http.expectOne('/api/v1/cortes/7').flush(corte);
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, http, elemento: fixture.nativeElement as HTMLElement, descargar };
}

const EN_CURSO: CorteDetalle = {
  ...CORTE,
  corridas: [
    {
      ...CORTE.corridas[0],
      id: 13,
      estado: 'EN_EJECUCION',
      finalizadaAt: null,
      cuadra: null,
      pctCruce: null,
    },
    ...CORTE.corridas,
  ],
};

/** La preparación completada de los cortes ya preparados. */
const PREPARACION_11: CorteDetalle['corridas'][number] = {
  ...CORTE.corridas[0],
  id: 11,
  tipo: 'PREPARACION',
  pctCruce: null,
};

const SIN_PREPARAR: CorteDetalle = {
  ...CORTE,
  etapas: { preparada: false, bancoListo: false, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 0 },
  corridas: [],
};

/** Preparado y decidido con el banco: el paso actual es conciliar (Corte-etapa3-v2). */
const POR_CONCILIAR: CorteDetalle = {
  ...CORTE,
  etapas: { ...CORTE.etapas, conciliada: false },
  corridas: [PREPARACION_11],
};

function progreso(cambios: Partial<Progreso>): Progreso {
  return {
    corridaId: 13,
    estado: 'EN_EJECUCION',
    paso: 'CRUZAR',
    pasoEtiqueta: 'Cruzar con las cuentas por cobrar',
    procesados: 120,
    total: 400,
    porcentaje: 30,
    etaSegundos: 14,
    iniciadaAt: '2026-12-01T10:05:00-05:00',
    actualizadoAt: '2026-12-01T10:05:06-05:00',
    error: null,
    enCola: false,
    posicionEnCola: null,
    corriendo: null,
    ...cambios,
  };
}

/** Una ruta para cualquier dirección: los enlaces que se pulsan navegan sin error. */
const RUTAS = [{ path: '**', children: [] }];

describe('Corte', () => {
  it('CP-024-01-6 muestra el historial con el resultado de cada corrida y lo que falta para cerrar', async () => {
    const { fixture, elemento, descargar } = await abrir();

    // El liquidador como título y el periodo como contexto (iteración 2, 1.6)
    // El encabezado del corte lo pone el espacio del corte, encima de las pestañas (F23 de la crítica 2)
    expect(elemento.querySelector('conc-encabezado')).toBeNull();
    const historial = elemento.querySelector('[aria-labelledby="titulo-historial"] .corridas') as HTMLElement;
    expect(historial.textContent).toContain('Conciliación');
    expect(historial.textContent).toContain('Cuadra · 73,68 % de cruce');
    expect(elemento.textContent).toContain('Aún no se calcula');
    // Sin la tabla de liquidaciones: están en el estado de cuenta (I2-D12)
    expect(elemento.querySelector('[aria-labelledby="titulo-liquidaciones"]')).toBeNull();
    // La descarga pasa por la API para explicar su error (UXQ-06); va en «Salidas del corte», con su nombre (F20)
    boton(elemento.querySelector('.salidas') as HTMLElement, 'Resumen de la corrida 12').click();
    await fixture.whenStable();
    expect(descargar).toHaveBeenCalledWith('/api/v1/corridas/12/resumen.xlsx', 'resumen-de-la-corrida.xlsx');
  });

  it('la composición de la última corrida completada muestra cada término con vales con las cifras del backend', async () => {
    const { fixture, http, elemento } = await abrir();

    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const balance = elemento.querySelector('conc-balance-de-la-corrida') as HTMLElement;
    // La ecuación de control encabeza la composición: lo declarado y la diferencia en su celda (F5, AP-454)
    const ecuacion = balance.querySelector('conc-control') as HTMLElement;
    expect(ecuacion.querySelector('.veredicto')?.textContent?.trim()).toBe('Cuadra al centavo');
    expect(
      Array.from(ecuacion.querySelectorAll('.cifra')).map((cifra) =>
        Array.from(cifra.children).map((parte) => parte.textContent?.trim()),
      ),
    ).toEqual([
      ['Declarado por el liquidador', 'USD 9.876,54', '19 vales'],
      ['Diferencia contra lo declarado', 'USD 0,00', '0 vales'],
    ]);
    expect(ecuacion.querySelector('.destacada')).toBeNull();
    expect(balance.querySelector('tfoot')?.textContent).toContain('USD 9.876,54');
    const conciliadas = Array.from(balance.querySelectorAll('tbody tr')).find((fila) =>
      fila.textContent?.includes('Conciliado'),
    );
    expect(conciliadas?.textContent).toContain('14');
    expect(conciliadas?.textContent).toContain('USD 7.376,54');
    expect(balance.querySelectorAll('tbody tr').length).toBe(2);
    expect(balance.querySelectorAll('.segmento').length).toBe(2);
    expect(balance.textContent).toContain(
      'En cero: pendiente legítimo, esperando al banco, por confirmar, sobrante, registros excluidos y rechazado por el liquidador.',
    );
  });

  it('CP-RNF075-2 las cifras de la última corrida se muestran tal como llegan, con el porcentaje en formato local', async () => {
    const { fixture, http, elemento } = await abrir();

    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas[2].querySelector('.detalle')?.textContent?.trim()).toBe('Conciliado · 73,68 %');
    const declarado = elemento.querySelector('conc-balance-de-la-corrida conc-control .cifra') as HTMLElement;
    expect(Array.from(declarado.children).map((parte) => parte.textContent?.trim())).toEqual([
      'Declarado por el liquidador',
      'USD 9.876,54',
      '19 vales',
    ]);
  });

  it('CP-RNF070-173 «General» no tiene tarjetas de cifra: cada cifra se dice una vez, donde se usa (F8 y F28 de la crítica 2)', async () => {
    const { fixture, http, elemento } = await abrir();
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(elemento.querySelector('conc-tarjeta-de-cifra')).toBeNull();
    expect(elemento.querySelector('.cifras-de-la-pantalla')).toBeNull();
    // El total declarado, una vez en la pantalla; el porcentaje de cruce, en la etapa 3 y en su corrida del historial
    expect(elemento.textContent?.match(/USD 9\.876,54/g)).toHaveLength(2);
  });

  it('CP-RNF070-152 sin tarjetas de errores ni de cruces débiles: cada pendiente se dice una vez, en la lista para cerrar (F1, AP-454)', async () => {
    const { fixture, http, elemento } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 2 },
    });
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const cierre = elemento.querySelector('[aria-labelledby="titulo-cierre"]') as HTMLElement;
    expect(cierre.textContent).toContain('5 por resolver');
    // Sin el importe del backend, la lista no muestra «—»: dice solo cuántos (F1)
    expect(cierre.textContent).not.toContain('· —');
    expect(cierre.textContent).toContain('2 por confirmar');
    // Sin la sección «Lo que no se concilió»: con cruces por decidir no ofrecía nada que la lista no ofrezca (F10)
    expect(elemento.querySelector('.no-conciliado')).toBeNull();
    expect(elemento.textContent).not.toContain('Lo que no se concilió');
  });

  it('CP-RNF070-45 los cruces débiles por confirmar se dicen en la lista para cerrar, con su enlace; sin errores abiertos, la lista los da por listos', async () => {
    const { fixture, http, elemento } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, erroresAbiertos: 0, montoErroresAbiertos: '0.00', debilesPendientes: 2 },
    });

    http.expectOne('/api/v1/corridas/12').flush({
      ...CORRIDA_12,
      resultados: { ...CORRIDA_12.resultados!, erroresAbiertos: 0, propuestasDebiles: 2 },
      montos: { ...CORRIDA_12.montos!, erroresAbiertos: '0.00', propuestasDebiles: '143.72' },
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const errores = pasoDelCierre(elemento, 'Errores abiertos');
    expect(errores.classList).toContain('listo');
    expect(errores.querySelector('.detalle')?.textContent).toBe('Ninguno');
    expect(errores.querySelector('a')).toBeNull();
    const debiles = pasoDelCierre(elemento, 'Cruces débiles por confirmar');
    expect(debiles.querySelector('a')?.textContent).toBe('2 por confirmar');
    expect(debiles.querySelector('a')?.getAttribute('href')).toBe('/cortes/7/cruces');
  });

  it('CP-RNF070-68 los errores de la lista para cerrar son los de ahora, con su importe del backend: resueltos en la bandeja después de la corrida, bajan sin otra corrida (AP-375)', async () => {
    const { fixture, http, elemento } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, erroresAbiertos: 8, montoErroresAbiertos: '466.92' },
    });

    http.expectOne('/api/v1/corridas/12').flush({
      ...CORRIDA_12,
      resultados: { ...CORRIDA_12.resultados!, erroresAbiertos: 12 },
      montos: { ...CORRIDA_12.montos!, erroresAbiertos: '512.40' },
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const errores = pasoDelCierre(elemento, 'Errores abiertos');
    expect(errores.querySelector('a')?.textContent).toBe('8 por resolver · USD 466,92');
    expect(errores.querySelector('a')?.getAttribute('href')).toBe('/errores/7');
    // La composición sigue siendo la del final de la corrida, y dice cuál y cuándo terminó (F4, AP-454)
    const composicion = elemento.querySelector('conc-balance-de-la-corrida') as HTMLElement;
    expect(composicion.querySelector('.de-la-corrida')?.textContent?.replace(/\s+/g, ' ').trim()).toMatch(
      /^Corrida 12 · Conciliación · terminada el \d{2}-dic-2026 \d{2}:\d{2}$/,
    );
    expect(composicion.textContent).toContain('Lo resuelto después no cambia estas cifras');
  });

  it('CP-RNF070-67 los débiles de la lista para cerrar son los de ahora: confirmados después de la corrida, ya no piden nada y no muestran el importe de la corrida (AP-327)', async () => {
    const { fixture, http, elemento } = await abrir({ ...CORTE, checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 0 } });

    http.expectOne('/api/v1/corridas/12').flush({
      ...CORRIDA_12,
      resultados: { ...CORRIDA_12.resultados!, propuestasDebiles: 1 },
      montos: { ...CORRIDA_12.montos!, propuestasDebiles: '143.72' },
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const debiles = pasoDelCierre(elemento, 'Cruces débiles por confirmar');
    expect(debiles.classList).toContain('listo');
    expect(debiles.querySelector('.detalle')?.textContent).toBe('Ninguno');
    expect(debiles.querySelector('a')).toBeNull();
    expect(elemento.querySelector('[aria-labelledby="titulo-cierre"]')?.textContent).not.toContain('USD 143,72');
  });

  it('la lista para cerrar marca lo que está listo y lleva a donde se resuelve lo pendiente, sin contar los pasos (D6)', async () => {
    const { elemento } = await abrir();

    const pasos = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-cierre"] li'));
    expect(elemento.textContent).not.toContain('de 6');
    // Los pendientes primero, en su orden, y después los listos (plan de la iteración 2, 1.13)
    expect(pasos.map((paso) => paso.querySelector('.texto')?.textContent)).toEqual([
      'Errores abiertos',
      'Exportaciones contabilizadas',
      'Cuenta transitoria en cero',
      // Los listos, también en el orden en que se resuelven: el banco primero (F7 de la crítica 2)
      'Vales esperando al banco',
      'Cruces débiles por confirmar',
      'Sobrantes sin exportar',
    ]);
    expect(pasos.map((paso) => paso.querySelector('.solo-lector')?.textContent)).toEqual([
      'Pendiente:',
      'Pendiente:',
      'Pendiente:',
      'Listo:',
      'Listo:',
      'Listo:',
    ]);
    expect(pasos[0].querySelector('a')?.textContent).toBe('5 por resolver · USD 2.500,00');
    expect(pasos[0].querySelector('a')?.getAttribute('href')).toBe('/errores/7');
    expect(pasos[2].textContent).toContain('Aún no se calcula');
  });

  it('CP-026-01-5 mientras la corrida está en curso, su avance ocupa el lugar del botón: paso, n de m, porcentaje y lo que falta', async () => {
    const { fixture, http, elemento } = await abrir(EN_CURSO);

    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({}));
    await fixture.whenStable();
    fixture.detectChanges();

    const avance = elemento.querySelector('.paso-actual [aria-labelledby="titulo-avance"]') as HTMLElement;
    // Sin región viva propia: los números cambian cada 2 s (F23)
    expect(avance.hasAttribute('aria-live')).toBe(false);
    expect(avance.textContent).toContain('Cruzar con las cuentas por cobrar: 120 de 400 · 30 %');
    expect(avance.textContent).toContain('faltan unos 14 s');
    // Salir no detiene la corrida, y se dice (F25, AP-454)
    expect(avance.querySelector('.ayuda')?.textContent).toBe('Puede salir de esta pantalla: la corrida no se detiene.');
    expect(avance.querySelector('mat-progress-bar')?.getAttribute('aria-valuenow')).toBe('30');
    // No se puede lanzar otra: no hay botón principal
    expect(elemento.querySelectorAll('[mat-flat-button]')).toHaveLength(0);
    expect(elemento.querySelectorAll('.etapas button')).toHaveLength(0);
  });

  it('CP-026-01-9 si la corrida espera su turno, dice su posición y cuántas corren, sin barra ni tiempo estimado (AP-391)', async () => {
    const { fixture, http, elemento } = await abrir(EN_CURSO);

    const enCola = { paso: 'PREPARAR', pasoEtiqueta: 'Preparar', procesados: 0, total: 0, porcentaje: 0, etaSegundos: null };
    http
      .expectOne('/api/v1/corridas/13/progreso')
      .flush(progreso({ ...enCola, enCola: true, posicionEnCola: 2, corriendo: 7 }));
    await fixture.whenStable();
    fixture.detectChanges();

    const avance = elemento.querySelector('.paso-actual [aria-labelledby="titulo-avance"]') as HTMLElement;
    // Sin región viva propia: los números cambian cada 2 s (F23)
    expect(avance.hasAttribute('aria-live')).toBe(false);
    expect(avance.textContent).toContain('En cola: posición 2. Corren 7 corridas; la suya empieza en cuanto termine una.');
    expect(avance.querySelector('mat-progress-bar')).toBeNull();
    expect(avance.textContent).not.toContain('faltan');
    // Tampoco se puede lanzar otra mientras espera
    expect(elemento.querySelectorAll('[mat-flat-button]')).toHaveLength(0);
  });

  it('CP-026-01-6 cuando la corrida termina deja de sondear y vuelve a leer el corte', async () => {
    const { fixture, http } = await abrir(EN_CURSO);

    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({ estado: 'COMPLETADA', porcentaje: 100 }));
    // El avance lo sigue ProgresoService (UXT-08): al terminar, la pantalla vuelve a pedir el corte
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();

    http.expectOne('/api/v1/cortes/7').flush(CORTE);
  });

  it('CP-RNF070-160 el lector de pantalla oye el paso de la corrida y su final, no cada número que cambia cada 2 s (F23, AP-454)', async () => {
    const { fixture, http, elemento } = await abrir(EN_CURSO);
    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({}));
    await fixture.whenStable();
    fixture.detectChanges();

    const avance = elemento.querySelector('.paso-actual [aria-labelledby="titulo-avance"]') as HTMLElement;
    expect(avance.hasAttribute('aria-live')).toBe(false);
    const estado = elemento.querySelector('p.solo-lector[role="status"]') as HTMLElement;
    expect(estado.textContent).toBe('Conciliación en curso: Cruzar con las cuentas por cobrar.');
    expect(estado.textContent).not.toContain('120');
  });

  it('CP-026-01-7 si la última corrida falló, dice en qué paso y por qué, y que nada se contabilizó', async () => {
    const fallido: CorteDetalle = {
      ...CORTE,
      corridas: [{ ...EN_CURSO.corridas[0], estado: 'FALLIDA', finalizadaAt: '2026-12-01T10:06:00-05:00' }],
    };
    const { fixture, http, elemento } = await abrir(fallido);

    http
      .expectOne('/api/v1/corridas/13/progreso')
      .flush(progreso({ estado: 'FALLIDA', etaSegundos: null, error: 'Falló un paso del job: LecturaNoValida' }));
    await fixture.whenStable();
    fixture.detectChanges();

    // El fallo va en el paso actual, en peligro, con su salida (F18, AP-454)
    const aviso = elemento.querySelector('.paso-actual conc-alerta.fallo') as HTMLElement;
    expect(aviso.querySelector('.alerta')?.classList).toContain('alerta--peligro');
    expect(aviso.textContent).toContain('La última conciliación falló');
    expect(aviso.textContent).toContain('En el paso «Cruzar con las cuentas por cobrar»: Falló un paso del job');
    expect(aviso.textContent).toContain('Nada se contabilizó');
    // Con el nombre de la pantalla del menú, no el interno (F14, AP-454)
    const ir = aviso.querySelector('a') as HTMLAnchorElement;
    expect(ir.textContent?.trim()).toBe('Ir a Archivos recibidos, con los de este liquidador');
    // Filtrada por el liquidador del corte (F15 de la crítica 2)
    expect(ir.getAttribute('href')).toBe('/ingesta?liquidador=1');
    expect(aviso.textContent).not.toContain('ingesta');
    expect(elemento.querySelector('.aviso-de-fallo')).toBeNull();
  });

  it('CP-RNF070-161 si la conciliación falló, la acción del paso es «Volver a intentar» y vuelve a lanzar la misma etapa (F18, AP-454)', async () => {
    const fallido: CorteDetalle = {
      ...POR_CONCILIAR,
      corridas: [{ ...EN_CURSO.corridas[0], estado: 'FALLIDA', finalizadaAt: '2026-12-01T10:06:00-05:00' }],
    };
    const { fixture, http, elemento } = await abrir(fallido);
    http.expectOne('/api/v1/corridas/13/progreso').flush(progreso({ estado: 'FALLIDA', etaSegundos: null, error: 'Sin conexión' }));
    await fixture.whenStable();
    fixture.detectChanges();

    const principales = Array.from(elemento.querySelectorAll<HTMLButtonElement>('[mat-flat-button]'));
    expect(principales.map((boton) => boton.textContent?.trim())).toEqual(['Volver a intentar']);
    expect(elemento.querySelector('.paso-actual conc-alerta.fallo')?.textContent).toContain('vuelva a intentarlo');
    principales[0].click();
    const lanzar = http.expectOne('/api/v1/corridas');
    expect(lanzar.request.body).toEqual({ bancoId: 1, corteId: 7, etapa: 'CONCILIAR' });
    lanzar.flush({ corridaId: 14, estado: 'EN_EJECUCION' });
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7').flush(POR_CONCILIAR);
  });

  it('CP-RNF070-162 al lanzar la etapa, el foco pasa al título del paso, que se queda; si no se pudo lanzar, al porqué, junto a la acción (F8, F17, AP-454)', async () => {
    const { fixture, http, elemento } = await abrir(POR_CONCILIAR);
    boton(elemento, 'Conciliar con las cuentas por cobrar').click();
    http.expectOne('/api/v1/corridas').flush({ corridaId: 13, estado: 'EN_EJECUCION' });
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7').flush(POR_CONCILIAR);
    await fixture.whenStable();
    await new Promise((resolver) => setTimeout(resolver));
    TestBed.tick();
    expect(document.activeElement).toBe(elemento.querySelector('.paso-actual .titulo-del-paso'));

    boton(elemento, 'Conciliar con las cuentas por cobrar').click();
    http
      .expectOne('/api/v1/corridas')
      .flush({ title: 'Hay una corrida en curso' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    await new Promise((resolver) => setTimeout(resolver));
    TestBed.tick();
    const error = elemento.querySelector('.paso-actual #error-del-paso') as HTMLElement;
    expect(error.querySelector('conc-diagnostico')).not.toBeNull();
    expect(document.activeElement).toBe(error);
    // No va sobre el título de la pantalla
    expect(elemento.firstElementChild?.tagName).not.toBe('CONC-DIAGNOSTICO');
  });

  it('CP-052-01-5 quien opera ve «Reporte para el banco», que descarga el reporte del corte para su liquidador', async () => {
    const { fixture, elemento, descargar } = await abrir();
    boton(elemento.querySelector('.salidas') as HTMLElement, 'Reporte para el banco').click();
    await fixture.whenStable();
    expect(descargar).toHaveBeenCalledWith('/api/v1/cortes/7/reporte-banco.xlsx', 'reporte-banco.xlsx');
  });

  it('CP-RNF070-181 el reporte para el banco dice para qué es, unido al botón, y quien no opera no ve ni el botón ni el texto (F17)', async () => {
    const { elemento } = await abrir();
    const salidas = elemento.querySelector('.salidas') as HTMLElement;
    const paraQue = salidas.querySelector('#para-que-del-reporte') as HTMLElement;
    expect(paraQue.textContent).toContain('para enviarlo al liquidador');
    expect(paraQue.textContent).toContain('vales rechazados con la causa');
    expect(boton(salidas, 'Reporte para el banco').getAttribute('aria-describedby')).toBe('para-que-del-reporte');

    TestBed.resetTestingModule();
    TestBed.overrideProvider(Sesion, { useValue: { tieneRol: () => false } });
    const otro = await abrir();
    expect(otro.elemento.querySelector('#para-que-del-reporte')).toBeNull();
    expect(otro.elemento.textContent).not.toContain('Reporte para el banco');
  });

  it('CP-052-01-9 con el corte conciliado y sin cruces por decidir, quien opera descarga los rechazados del banco, los dos archivos de Funciones AX y el asiento de cobro (AP-492 a AP-494)', async () => {
    const { elemento, fixture, descargar } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 0 },
    });

    const seccion = elemento.querySelector('.salidas') as HTMLElement;
    boton(seccion, 'Rechazados del banco').click();
    await fixture.whenStable();
    boton(seccion, 'Funciones AX: con error').click();
    await fixture.whenStable();
    boton(seccion, 'Funciones AX: procesados').click();
    await fixture.whenStable();
    boton(seccion, 'Asiento de cobro').click();
    await fixture.whenStable();
    expect(descargar.mock.calls).toEqual([
      ['/api/v1/cortes/7/rechazados-banco.xlsx', 'rechazados-banco.xlsx'],
      ['/api/v1/cortes/7/pendientes-ax.xlsx', 'pendientes-ax.xlsx'],
      ['/api/v1/cortes/7/procesados-ax.xlsx', 'procesados-ax.xlsx'],
      ['/api/v1/cortes/7/asiento-cobro.xlsx', 'asiento-cobro.xlsx'],
    ]);
  });

  it('CP-052-01-12 si una descarga del corte falla, se explica junto a ella y el botón vuelve a estar disponible (UXQ-06; UXA-21)', async () => {
    const { elemento, fixture, descargar } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 0 },
    });
    descargar.mockRejectedValueOnce(
      new HttpErrorResponse({
        status: 409,
        error: { status: 409, quePaso: 'El corte no tiene una conciliación terminada', queHacer: 'Concilie el corte' },
      }),
    );

    const seccion = elemento.querySelector('.salidas') as HTMLElement;
    boton(seccion, 'Rechazados del banco').click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(seccion.querySelector('conc-diagnostico')?.textContent).toContain('El corte no tiene una conciliación terminada');
    expect(boton(seccion, 'Rechazados del banco').disabled).toBe(false);
  });

  it('CP-052-01-10 con cruces propuestos por decidir, dice cuántos faltan en lugar de ofrecer los archivos; los cruces se abren desde la lista para cerrar', async () => {
    const { elemento } = await abrir({ ...CORTE, checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 7 } });

    const seccion = elemento.querySelector('.salidas') as HTMLElement;
    expect(seccion.textContent?.replace(/\s+/g, ' ')).toContain('confirmen o rechacen los 7 cruces propuestos');
    expect(boton(seccion, 'Rechazados del banco')).toBeUndefined();
    expect(boton(seccion, 'Funciones AX: con error')).toBeUndefined();
    expect(boton(seccion, 'Funciones AX: procesados')).toBeUndefined();
    expect(boton(seccion, 'Asiento de cobro')).toBeUndefined();
    expect(pasoDelCierre(elemento, 'Cruces débiles por confirmar').querySelector('a')?.getAttribute('href')).toBe(
      '/cortes/7/cruces',
    );
  });

  it('CP-052-01-11 sin la conciliación terminada no hay archivos de rechazados', async () => {
    const { elemento } = await abrir(POR_CONCILIAR);

    const seccion = elemento.querySelector('.salidas') as HTMLElement;
    expect(boton(seccion, 'Rechazados del banco')).toBeUndefined();
    expect(seccion.textContent).not.toContain('Funciones AX');
    expect(boton(seccion, 'Asiento de cobro')).toBeUndefined();
  });

  it('CP-019-01-3 con el banco decidido, el único botón principal concilia; el encabezado solo navega y no hay «Volver a preparar»', async () => {
    const { fixture, http, elemento } = await abrir(POR_CONCILIAR);

    const principales = Array.from(elemento.querySelectorAll<HTMLButtonElement>('[mat-flat-button]'));
    expect(principales.map((boton) => boton.textContent?.trim())).toEqual(['Conciliar con las cuentas por cobrar']);
    expect(principales[0].closest('.paso-actual')).not.toBeNull();
    // Sin «Paso 3 de 4»: la franja ya dice cuál es el actual (F9, AP-454)
    expect(elemento.querySelector('.paso-actual')?.textContent).not.toContain('de 4');
    // Preparar otra vez no es una acción del panel: el paso 1 vuelve a ser el actual cuando llega otro archivo validado
    expect(boton(elemento, 'Preparar')).toBeUndefined();
    expect(elemento.textContent).not.toContain('Volver a preparar');
    // Sin menú de acciones (F20, AP-454)
    expect(elemento.querySelector('button[aria-label="Más acciones"]')).toBeNull();
    // Sin las líneas sueltas de motivos bajo la franja
    expect(elemento.querySelector('#motivo-preparar, #motivo-conciliar')).toBeNull();
    principales[0].click();

    const lanzar = http.expectOne('/api/v1/corridas');
    expect(lanzar.request.body).toEqual({ bancoId: 1, corteId: 7, etapa: 'CONCILIAR' });
    lanzar.flush({ corridaId: 13, estado: 'EN_EJECUCION' });
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7').flush(POR_CONCILIAR);
  });

  it('CP-019-01-13 con el banco listo, la etapa 2 dice cuántas liquidaciones tienen varias acreditaciones por revisar y que sus vales esperan (AP-296)', async () => {
    const porRevisar: CorteDetalle = {
      ...POR_CONCILIAR,
      etapas: { ...POR_CONCILIAR.etapas, liquidacionesPorRevisar: 1, valesEsperandoBanco: 4 },
    };
    const { elemento } = await abrir(porRevisar);

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas[1].querySelector('.detalle')?.textContent?.trim()).toBe('Lista para conciliar · 1 por revisar');
    const notas = Array.from(elemento.querySelectorAll('.etapas .paso-actual [role="note"]')).map((nota) => nota.textContent);
    expect(notas[0]).toContain('1 liquidación por revisar');
    expect(notas[0]).toContain('Tiene varias acreditaciones posibles. No frena la conciliación');
    expect(notas[1]).toContain('4 vales esperan al banco');
  });

  it('CP-RNF070-157 la liquidación que pide una decisión va en advertencia, con el camino al estado de cuenta (F11, AP-454)', async () => {
    const porRevisar: CorteDetalle = {
      ...POR_CONCILIAR,
      etapas: { ...POR_CONCILIAR.etapas, liquidacionesPorRevisar: 2 },
    };
    const { elemento } = await abrir(porRevisar);

    const decision = elemento.querySelector('.paso-actual conc-alerta.decision') as HTMLElement;
    expect(decision.querySelector('.alerta')?.classList).toContain('alerta--advertencia');
    // Las mismas palabras que la pestaña y la etapa 2 (F1 de la crítica 2)
    expect(decision.querySelector('.titulo')?.textContent?.trim()).toBe('2 liquidaciones por revisar');
    expect(decision.textContent).toContain('Tienen varias acreditaciones posibles. No frenan la conciliación');
    const enlace = decision.querySelector('a') as HTMLAnchorElement;
    expect(enlace.textContent?.trim()).toBe('Decidir en el estado de cuenta');
    expect(enlace.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
  });

  it('CP-RNF070-158 antes de conciliar, un cero no lleva visto: dice «Se sabe al conciliar» en neutro y no cuenta como pendiente (F2, AP-454)', async () => {
    const { elemento } = await abrir({
      ...POR_CONCILIAR,
      checklistCierre: { ...CORTE.checklistCierre, erroresAbiertos: 0, montoErroresAbiertos: '0.00' },
    });

    for (const texto of ['Errores abiertos', 'Cruces débiles por confirmar', 'Sobrantes sin exportar']) {
      const paso = pasoDelCierre(elemento, texto);
      expect(paso.classList).toContain('se-sabe');
      expect(paso.classList).not.toContain('listo');
      expect(paso.querySelector('.detalle')?.textContent).toBe('Se sabe al conciliar');
      expect(paso.querySelector('.solo-lector')?.textContent).toBe('Aún no se sabe:');
      expect(paso.querySelector('a')).toBeNull();
    }
    // Lo que sí se sabe sigue igual: los vales esperando al banco ya se saben al preparar
    expect(pasoDelCierre(elemento, 'Vales esperando al banco').classList).toContain('listo');
  });

  it('CP-RNF070-171 con el corte cerrado, la composición avisa que sus cifras son de la corrida y no del cierre; los términos se definen a un clic (F9, F24 de la crítica 2)', async () => {
    const { fixture, http, elemento } = await abrir({ ...CORTE, estado: 'CERRADO', estadoCorte: 'CERRADO' });
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const balance = elemento.querySelector('conc-balance-de-la-corrida') as HTMLElement;
    const aviso = balance.querySelector('conc-alerta.de-la-corrida-no-del-cierre') as HTMLElement;
    expect(aviso.querySelector('.titulo')?.textContent?.trim()).toBe('Cifras de la corrida, no del cierre');
    expect(aviso.textContent).toContain('Estas cifras son las de la corrida 12');
    expect(balance.textContent).not.toContain('se ve al día en las pestañas del corte');

    const definiciones = balance.querySelector('details.definiciones') as HTMLDetailsElement;
    expect(definiciones.querySelector('summary')?.textContent?.trim()).toBe('Qué significa cada categoría');
    expect(Array.from(definiciones.querySelectorAll('dt')).map((termino) => termino.textContent?.trim())).toEqual([
      'Pendiente legítimo',
      'Esperando al banco',
      'Por confirmar',
      'Registros excluidos',
    ]);
  });

  it('CP-RNF070-172 antes de conciliar, las exportaciones y la transitoria no encabezan la lista: dicen cuándo se sabrá, sin códigos internos (F2, F18, F19 de la crítica 2)', async () => {
    const { elemento } = await abrir(POR_CONCILIAR);

    const exportaciones = pasoDelCierre(elemento, 'Exportaciones contabilizadas');
    expect(exportaciones.classList).toContain('se-sabe');
    expect(exportaciones.querySelector('.detalle')?.textContent).toBe('Se sabe al conciliar');
    const transitoria = pasoDelCierre(elemento, 'Cuenta transitoria en cero');
    expect(transitoria.classList).toContain('se-sabe');
    expect(transitoria.querySelector('.detalle')?.textContent).toBe('Aún no se calcula');
    expect(elemento.textContent).not.toContain('RB-5');
    TestBed.resetTestingModule();

    // Conciliado, la transitoria sin calcular sigue pendiente: el cierre la exige
    const conciliado = await abrir();
    const despues = pasoDelCierre(conciliado.elemento, 'Cuenta transitoria en cero');
    expect(despues.classList).not.toContain('se-sabe');
    expect(despues.querySelector('.solo-lector')?.textContent).toBe('Pendiente:');
  });

  it('CP-RNF070-159 con el corte cerrado la lista se llama «Condiciones del cierre»; la transitoria y las exportaciones dicen qué son (F16, F19, AP-454)', async () => {
    const { elemento } = await abrir({
      ...CORTE,
      estado: 'CERRADO',
      estadoCorte: 'CERRADO',
      checklistCierre: {
        ...CORTE.checklistCierre,
        erroresAbiertos: 0,
        montoErroresAbiertos: '0.00',
        exportacionesContabilizadas: true,
        transitoriaCero: true,
      },
    });

    expect(elemento.querySelector('#titulo-cierre')?.textContent?.trim()).toBe('Condiciones del cierre');
    expect(pasoDelCierre(elemento, 'Exportaciones contabilizadas').querySelector('.ayuda')?.textContent).toBe(
      'Los archivos entregados al ERP, con su documento registrado.',
    );
    expect(pasoDelCierre(elemento, 'Cuenta transitoria en cero').querySelector('.ayuda')?.textContent).toBe(
      'La cuenta puente de la liquidación: recibe los vales liquidados y las partidas del banco, y debe quedar en cero al cerrar el corte.',
    );
    TestBed.resetTestingModule();

    // Si no está en cero, dice su saldo tal como lo da el servidor
    const abierto = await abrir({
      ...CORTE,
      transitoria: '125.40',
      checklistCierre: { ...CORTE.checklistCierre, transitoriaCero: false },
    });
    expect(pasoDelCierre(abierto.elemento, 'Cuenta transitoria en cero').querySelector('.detalle')?.textContent).toBe(
      'No · USD 125,40',
    );
    expect(abierto.elemento.querySelector('#titulo-cierre')?.textContent?.trim()).toBe('Cerrar el corte');
  });

  it('CP-003-03-8 un corte con archivos rechazados avisa en rojo de que está incompleto antes de preparar, sin quitar el botón (AP-407)', async () => {
    const archivosRechazados = [{ id: 13, nombre: 'sintetico-visa.xls', motivo: 'El total de un bloque no cuadra' }];
    const { elemento } = await abrir({ ...SIN_PREPARAR, archivosRechazados });

    const aviso = elemento.querySelector('conc-archivos-rechazados [role="alert"]');
    expect(aviso?.textContent).toContain('Corte incompleto: falta 1 archivo que se rechazó. Resuélvalo antes de preparar');
    expect(aviso?.textContent).toContain('sintetico-visa.xls');
    expect(aviso?.textContent).toContain('El total de un bloque no cuadra');
    expect(elemento.querySelector('.paso-actual button')?.textContent).toContain('Preparar el corte');
  });

  it('CP-003-03-9 por conciliar, el aviso dice que los vales de los archivos rechazados no están (AP-407)', async () => {
    const archivosRechazados = [
      { id: 13, nombre: 'sintetico-visa.xls', motivo: 'No cuadra' },
      { id: 22, nombre: 'sintetico-mastercard.xls', motivo: 'No cuadra' },
    ];
    const { elemento } = await abrir({ ...POR_CONCILIAR, archivosRechazados });

    expect(elemento.querySelector('conc-archivos-rechazados')?.textContent).toContain(
      'Corte incompleto: faltan 2 archivos que se rechazaron y sus vales no están en esta conciliación',
    );
    expect(elemento.querySelector('.paso-actual button')?.textContent).toContain('Conciliar con las cuentas por cobrar');
  });

  it('CP-003-03-10 sin archivos rechazados, el corte no avisa de nada (AP-407)', async () => {
    const { elemento } = await abrir(POR_CONCILIAR);

    expect(elemento.querySelector('conc-archivos-rechazados')).toBeNull();
  });

  it('CP-019-01-10 sin preparar, el paso actual es preparar y los demás están bloqueados con la condición que los habilita', async () => {
    const { fixture, http, elemento } = await abrir(SIN_PREPARAR);

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas.map((etapa) => etapa.querySelector('.detalle')?.textContent?.trim())).toEqual([
      'Paso actual',
      'Se habilita al preparar',
      'Se habilita al decidir con el banco',
      'Se habilita al conciliar',
    ]);
    expect(etapas[0].getAttribute('aria-current')).toBe('step');
    // Los bloqueados no tienen acciones
    expect(etapas.slice(1).flatMap((etapa) => Array.from(etapa.querySelectorAll('a, button')))).toHaveLength(0);
    expect(elemento.querySelector('.paso-actual .titulo-del-paso')?.textContent).toBe('Preparar el corte');
    expect(elemento.querySelector('.paso-actual .explicacion')?.textContent).toContain('No contabiliza nada.');
    // Sin cifras todavía: ni tarjetas ni composición, sino el estado vacío
    expect(elemento.querySelectorAll('conc-tarjeta-de-cifra')).toHaveLength(0);
    expect(elemento.querySelector('[aria-label="Cifras del corte"] conc-estado-vacio')?.textContent).toContain(
      'Aún no hay cifras de este corte',
    );
    expect(elemento.textContent).not.toContain('Primero prepare el corte.');
    // Las corridas, con título y detalle como la composición (polish de la crítica 2)
    const sinCorridas = elemento.querySelector('[aria-labelledby="titulo-historial"] conc-estado-vacio') as HTMLElement;
    expect(sinCorridas.textContent).toContain('Aún no hay corridas');
    expect(sinCorridas.textContent).toContain('Empiece por preparar el corte.');

    const principales = Array.from(elemento.querySelectorAll<HTMLButtonElement>('[mat-flat-button]'));
    expect(principales.map((boton) => boton.textContent?.trim())).toEqual(['Preparar el corte']);
    principales[0].click();
    const lanzar = http.expectOne('/api/v1/corridas');
    expect(lanzar.request.body).toEqual({ bancoId: 1, corteId: 7, etapa: 'PREPARAR' });
    lanzar.flush({ corridaId: 13, estado: 'EN_EJECUCION' });
    await fixture.whenStable();
    http.expectOne('/api/v1/cortes/7').flush(SIN_PREPARAR);
  });

  it('CP-019-01-11 preparado con liquidaciones por decidir: el paso actual lleva al estado de cuenta y el cruce se calcula al conciliar', async () => {
    const preparado: CorteDetalle = {
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, valesEsperandoBanco: 18 },
      etapas: { preparada: true, bancoListo: false, liquidacionesPorDecidir: 3, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 18 },
      corridas: [PREPARACION_11],
    };
    const { fixture, http, elemento } = await abrir(preparado);
    http.expectOne('/api/v1/corridas/11').flush({ ...CORRIDA_12, id: 11, tipo: 'PREPARACION', pctCruce: null });
    await fixture.whenStable();
    fixture.detectChanges();

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas[0].textContent).toContain('Lista:');
    expect(etapas[0].querySelector('.detalle')?.textContent).toBe('Preparado · 19 vales');
    expect(etapas[1].textContent).toContain('Paso actual:');
    expect(etapas[1].getAttribute('aria-current')).toBe('step');
    expect(elemento.querySelector('.paso-actual .explicacion')?.textContent).toBe(
      'Faltan por decidir 3 liquidaciones frente al estado de cuenta.',
    );
    expect(elemento.querySelector('.etapas [role="note"]')?.textContent).toContain('18 vales esperan al banco');
    const principales = Array.from(elemento.querySelectorAll('[mat-flat-button]'));
    expect(principales.map((enlace) => enlace.textContent?.trim())).toEqual(['Ir al estado de cuenta']);
    expect(principales[0].getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    // Sin una tarjeta «Cruce: —» antes de conciliar (F28 de la crítica 2): el cruce llega con su etapa
    expect(elemento.querySelector('conc-tarjeta-de-cifra')).toBeNull();
    expect(etapas[2].querySelector('.detalle')?.textContent?.trim()).toBe('Se habilita al decidir con el banco');
    const historial = elemento.querySelector('[aria-labelledby="titulo-historial"] .corridas') as HTMLElement;
    expect(historial.textContent).toContain('Preparación');
    const cierre = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-cierre"] li'));
    expect(cierre.find((paso) => paso.textContent?.includes('Vales esperando al banco'))?.textContent).toContain(
      '18 esperan su pago',
    );
  });

  it('AP-411 preparado y sin estado de cuenta, el paso 2 sigue siendo el actual, dice que falta cargarlo y no deja conciliar', async () => {
    const { elemento } = await abrir({
      ...CORTE,
      etapas: { preparada: true, bancoListo: false, liquidacionesPorDecidir: 0, liquidacionesPorRevisar: 0, conciliada: false, valesEsperandoBanco: 18 },
    });

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas[1].textContent).toContain('Paso actual:');
    expect(etapas[1].textContent).not.toContain('Decidido');
    expect(elemento.querySelector('.paso-actual .explicacion')?.textContent).toBe(
      'Falta cargar el estado de cuenta: ninguno trae créditos en las fechas del corte.',
    );
    expect(Array.from(elemento.querySelectorAll('.paso-actual [mat-flat-button]')).map((b) => b.textContent?.trim())).toEqual([
      'Ir al estado de cuenta',
    ]);
  });

  it('CP-019-01-18 conciliado, el paso actual es cerrar: la lista para cerrar va en él y el botón lleva al primer pendiente (F3, AP-454)', async () => {
    const { fixture, http, elemento } = await abrir();
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas[2].querySelector('.detalle')?.textContent).toBe('Conciliado · 73,68 %');
    expect(etapas[3].getAttribute('aria-current')).toBe('step');
    expect(elemento.querySelector('.paso-actual')?.textContent).not.toContain('Paso 4 de 4');
    // La lista está en el paso actual, nombrada por su título, y no se repite en la columna lateral
    const lista = elemento.querySelector('.paso-actual .lista-del-cierre') as HTMLElement;
    expect(lista.getAttribute('aria-labelledby')).toBe('titulo-cierre');
    expect(elemento.querySelector('#titulo-cierre')?.textContent).toBe('Cerrar el corte');
    expect(elemento.querySelectorAll('.lista-del-cierre')).toHaveLength(1);
    expect(elemento.querySelector('.lateral')?.textContent).not.toContain('Para cerrar el corte');
    // Una sola acción principal: abre el primer pendiente, no desplaza la página
    const principales = Array.from(elemento.querySelectorAll<HTMLAnchorElement>('[mat-flat-button]'));
    expect(principales.map((enlace) => enlace.textContent?.trim())).toEqual(['Resolver los errores abiertos']);
    expect(principales[0].getAttribute('href')).toBe('/errores/7');
  });

  it('CP-RNF070-154 en la etapa 4, el botón sigue el orden de la lista; sin pendientes con pantalla no hay botón y se dice por qué (F3, AP-454)', async () => {
    const sinErrores = { ...CORTE.checklistCierre, erroresAbiertos: 0, montoErroresAbiertos: '0.00' };
    const primero = await abrir({ ...CORTE, checklistCierre: { ...sinErrores, sobrantesSinExportar: 3 } });
    expect(
      Array.from(primero.elemento.querySelectorAll('.paso-actual [mat-flat-button]')).map((b) => [
        b.textContent?.trim(),
        b.getAttribute('href'),
      ]),
    ).toEqual([['Exportar los sobrantes', '/cortes/7/sobrantes']]);
    TestBed.resetTestingModule();

    // Las exportaciones se contabilizan en el archivo para el ERP
    const segundo = await abrir({ ...CORTE, checklistCierre: sinErrores });
    expect(segundo.elemento.querySelector('.paso-actual [mat-flat-button]')?.getAttribute('href')).toBe('/cortes/7/erp');
    TestBed.resetTestingModule();

    // Solo falta la cuenta transitoria, que el panel no resuelve: sin botón, con su motivo
    const tercero = await abrir({ ...CORTE, checklistCierre: { ...sinErrores, exportacionesContabilizadas: true } });
    expect(tercero.elemento.querySelector('.paso-actual [mat-flat-button]')).toBeNull();
    expect(tercero.elemento.querySelector('.paso-actual .motivo')?.textContent?.trim()).toBe(
      'Lo que queda no se resuelve desde el panel.',
    );
  });

  it('CP-RNF070-174 en la etapa 4 los pendientes van por dependencia, el banco primero, y el botón lleva al primero; la alerta no repite su enlace (F7 de la crítica 2)', async () => {
    const { elemento } = await abrir({
      ...CORTE,
      checklistCierre: { ...CORTE.checklistCierre, debilesPendientes: 2, valesEsperandoBanco: 4 },
      etapas: { ...CORTE.etapas, liquidacionesPorRevisar: 1, valesEsperandoBanco: 4 },
    });

    const pendientes = Array.from(elemento.querySelectorAll('.lista-del-cierre li'))
      .filter((paso) => paso.querySelector('.solo-lector')?.textContent === 'Pendiente:')
      .map((paso) => paso.querySelector('.texto')?.textContent);
    expect(pendientes.slice(0, 3)).toEqual(['Vales esperando al banco', 'Errores abiertos', 'Cruces débiles por confirmar']);
    const principal = elemento.querySelector('.paso-actual [mat-flat-button]') as HTMLAnchorElement;
    expect(principal.textContent?.trim()).toBe('Ir al estado de cuenta');
    expect(principal.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(elemento.querySelector('.paso-actual conc-alerta.decision a')).toBeNull();
    expect(elemento.querySelector('.paso-actual .explicacion')?.textContent).toContain('el banco, los errores y los cruces');
  });

  it('CP-RNF070-176 cada categoría de la composición lleva a los vales que hoy están en ese estado; los registros excluidos, no (F11 de la crítica 2)', async () => {
    const { fixture, http, elemento } = await abrir();
    http.expectOne('/api/v1/corridas/12').flush({
      ...CORRIDA_12,
      resultados: { ...CORRIDA_12.resultados!, excluidos: 2 },
      montos: { ...CORRIDA_12.montos!, excluidos: '0.00' },
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const filas = Array.from(elemento.querySelectorAll('conc-balance-de-la-corrida tbody tr'));
    const conciliado = filas.find((fila) => fila.textContent?.includes('Conciliado'))?.querySelector('a') as HTMLAnchorElement;
    expect(conciliado.getAttribute('href')).toBe('/cortes/7/vales?estado=CONCILIADA');
    // El nombre accesible empieza por el texto visible (2.5.3)
    expect(conciliado.textContent?.trim()).toBe('Conciliado, ver los vales que hoy están así');
    expect(filas.find((fila) => fila.textContent?.includes('Registros excluidos'))?.querySelector('a')).toBeNull();
  });

  it('CP-RNF070-177 cada corrida terminada abre su composición; una anterior lo dice y ofrece volver a la última (F14 de la crítica 2)', async () => {
    const conDos: CorteDetalle = {
      ...CORTE,
      corridas: [CORTE.corridas[0], { ...CORTE.corridas[0], id: 11, tipo: 'PREPARACION', pctCruce: null }],
    };
    const { fixture, http, elemento } = await abrir(conDos);
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();

    const corridas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-historial"] li'));
    expect(corridas[0].querySelector('.en-la-composicion')?.textContent).toBe('Su composición está a la vista');
    const ver = corridas[1].querySelector('a.ver-composicion') as HTMLAnchorElement;
    expect(ver.textContent?.trim()).toBe('Ver su composición, corrida 11');
    expect(ver.getAttribute('href')).toBe('/?corrida=11');

    // Elegida en la dirección: se pide y se muestra esa corrida, que dice que no es la última
    fixture.componentRef.setInput('corrida', '11');
    fixture.detectChanges();
    http.expectOne('/api/v1/corridas/11').flush({ ...CORRIDA_12, id: 11, tipo: 'PREPARACION', pctCruce: null });
    await fixture.whenStable();
    fixture.detectChanges();
    const balance = elemento.querySelector('conc-balance-de-la-corrida') as HTMLElement;
    expect(balance.querySelector('.de-la-corrida')?.textContent).toContain('Corrida 11');
    expect(balance.querySelector('.anterior')?.textContent).toContain('No es la última corrida terminada.');
    expect(balance.querySelector('.anterior a')?.textContent?.trim()).toBe('Ver la última');
    await new Promise((resolver) => setTimeout(resolver));
    TestBed.tick();
    expect(document.activeElement?.id).toBe('titulo-balance');

    // Una corrida que no es del corte se ignora: queda la última
    fixture.componentRef.setInput('corrida', '99');
    fixture.detectChanges();
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(balance.querySelector('.anterior')).toBeNull();
  });

  it('CP-RNF070-155 la ecuación que cuadra no dice que el corte esté listo para cerrar; si no cuadra, destaca la diferencia (F5, AP-454)', async () => {
    const { fixture, http, elemento } = await abrir();
    http.expectOne('/api/v1/corridas/12').flush(CORRIDA_12);
    await fixture.whenStable();
    fixture.detectChanges();
    const balance = elemento.querySelector('conc-balance-de-la-corrida') as HTMLElement;
    expect(balance.querySelector('[role="note"]')?.textContent).toBe(
      'Cuadrar no es estar listo para cerrar: el corte aún tiene pendientes.',
    );
    TestBed.resetTestingModule();

    const otro = await abrir();
    otro.http.expectOne('/api/v1/corridas/12').flush({
      ...CORRIDA_12,
      resultados: { ...CORRIDA_12.resultados!, ecuacionOk: false, diferencia: { conteo: 1, monto: '12.30' } },
    });
    await otro.fixture.whenStable();
    otro.fixture.detectChanges();
    const ecuacion = otro.elemento.querySelector('conc-balance-de-la-corrida conc-control') as HTMLElement;
    expect(ecuacion.querySelector('.veredicto')?.textContent?.trim()).toBe('No cuadra');
    expect(ecuacion.querySelector('.destacada')?.textContent).toContain('USD 12,30');
    expect(ecuacion.querySelector('.destacada')?.textContent).toContain('1 vale');
    expect(otro.elemento.querySelector('conc-balance-de-la-corrida [role="note"]')).toBeNull();
  });

  it('CP-019-01-19 quien no opera ve la franja y el paso actual con su texto, sin botones', async () => {
    TestBed.overrideProvider(Sesion, { useValue: { tieneRol: () => false } });
    const { elemento } = await abrir(POR_CONCILIAR);

    expect(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li')).toHaveLength(4);
    expect(elemento.querySelector('.paso-actual .titulo-del-paso')?.textContent).toBe('Conciliar con las cuentas por cobrar');
    expect(elemento.querySelectorAll('.etapas button, [mat-flat-button]')).toHaveLength(0);
    expect(elemento.textContent).not.toContain('Archivo para el ERP');
  });

  it('CP-019-01-20 con el corte cerrado, todas las etapas están listas y en lugar del paso actual dice que está cerrado', async () => {
    const { elemento } = await abrir({ ...CORTE, estado: 'CERRADO', estadoCorte: 'CERRADO' });

    const etapas = Array.from(elemento.querySelectorAll('[aria-labelledby="titulo-etapas"] .pasos li'));
    expect(etapas.map((etapa) => etapa.querySelector('.solo-lector')?.textContent?.trim())).toEqual([
      'Lista:',
      'Lista:',
      'Lista:',
      'Lista:',
    ]);
    expect(etapas[3].querySelector('.detalle')?.textContent).toBe('Cerrado');
    expect(elemento.querySelector('[aria-current="step"]')).toBeNull();
    expect(elemento.querySelector('.cerrado')?.textContent).toContain('Corte cerrado');
    expect(elemento.querySelector('.sobretitulo')).toBeNull();
    expect(elemento.querySelectorAll('.etapas button, [mat-flat-button]')).toHaveLength(0);
  });

  it('CP-RNF070-66 el teclado recorre la franja y después el botón del paso actual, sin tabindex positivos', async () => {
    const { fixture, http, elemento } = await abrir(POR_CONCILIAR);
    http.expectOne('/api/v1/corridas/11').flush({ ...CORRIDA_12, id: 11, tipo: 'PREPARACION', pctCruce: null });
    await fixture.whenStable();
    fixture.detectChanges();

    const enFoco = Array.from(elemento.querySelectorAll<HTMLElement>('.etapas a[href], .etapas button:not([disabled])'));
    expect(enFoco.map((destino) => destino.textContent?.trim())).toEqual([
      'Ver la corrida 11',
      'Ver el estado de cuenta',
      'Conciliar con las cuentas por cobrar',
    ]);
    expect(enFoco[0].getAttribute('href')).toBe('/cortes/7#titulo-historial');
    expect(elemento.querySelector('[tabindex]:not([tabindex="0"]):not([tabindex="-1"])')).toBeNull();
    expect(elemento.querySelector('.etapas [aria-current="step"]')?.textContent).toContain(
      'Paso actual: 3. Conciliar con las cuentas por cobrar',
    );
  });
});

/** Un paso de «Para cerrar el corte» por su texto. */
function pasoDelCierre(elemento: HTMLElement, texto: string): HTMLElement {
  return Array.from(elemento.querySelectorAll<HTMLElement>('.lista-del-cierre li')).find(
    (paso) => paso.querySelector('.texto')?.textContent === texto,
  ) as HTMLElement;
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}
