import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideLocationMocks, SpyLocation } from '@angular/common/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DetalleDeVoucher, Pagina, TransaccionDelCorte } from '../../core/api/contrato';
import { TransaccionesDelCorte } from './transacciones-del-corte';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';

const VOUCHER: TransaccionDelCorte = {
  transaccionId: 501,
  liquidacion: '000123',
  voucher: '004512',
  lote: '0007',
  autorizacion: 'A1B2C3',
  marca: 'DINERS',
  valorBruto: '125.40',
  comision: '5.02',
  estado: 'CONCILIADA',
  numeroDiarioAx: null,
};

/** El vale 501 con un cruce propuesto que no coincide en la fecha. Inventado. */
const DETALLE_501: DetalleDeVoucher = {
  vale: {
    transaccionId: 501,
    corteId: 7,
    bancoId: 1,
    liquidacion: '000123',
    lote: '0007',
    voucher: '004512',
    autorizacion: 'A1B2C3',
    marca: 'DINERS',
    fecha: '2026-11-12',
    valor: '125.40',
    estado: 'PROPUESTA_DEBIL',
    esRechazo: false,
  },
  origen: {
    transaccionId: 501,
    archivo: { archivoId: 3, nombre: 'LIQ-SINT.XLS', recibidoAt: '2026-11-18T14:00:00Z', origen: 'CARGA_MANUAL' },
    entrega: null,
    fila: 4,
    liquidacion: '000123',
    recibido: [],
  },
  cambios: [],
  cruce: {
    matchId: 30,
    tipo: 'DEBIL',
    estado: 'PROPUESTO',
    regla: 'vale-cxc-por-lote',
    corridaId: 13,
    cuentaPorCobrar: {
      partidaId: 880,
      lote: '0007',
      voucher: '004512',
      autorizacion: 'A1B2C3',
      fecha: '2026-11-13',
      valor: '125.40',
      asiento: 'AS-SINT-00018',
      perfil: 'TARJETAS SINTETICO',
    },
    diferenciaValor: '0.00',
    confirmadoPor: null,
    confirmadoAt: null,
    llaves: ['lote', 'voucher'],
    noCoinciden: ['fecha'],
    observacion: null,
  },
  calculos: [],
  error: null,
  sobrante: null,
  documentoDelErp: null,
  historia: [],
};

const UNA_PAGINA: Pagina<TransaccionDelCorte> = {
  content: [VOUCHER, { ...VOUCHER, transaccionId: 502, voucher: null, comision: null, estado: 'NO_CUADRADA' }],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

async function abrir() {
  await TestBed.configureTestingModule({
    imports: [TransaccionesDelCorte],
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideLocationMocks()],
  }).compileComponents();
  const fixture = TestBed.createComponent(TransaccionesDelCorte);
  fixture.componentRef.setInput('corteId', 7);
  fixture.componentRef.setInput('marcas', ['DINERS', 'DISCOVER']);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  return { fixture, http, estable, elemento: fixture.nativeElement as HTMLElement };
}

const delCorte = (peticion: { url: string }) => peticion.url === '/api/v1/cortes/7/transacciones';

/** La página del corte, con la lista dentro, para probarla con la dirección del navegador (AP-305). */
@Component({
  imports: [TransaccionesDelCorte],
  template: `<conc-transacciones-del-corte [corteId]="7" [marcas]="['DINERS', 'DISCOVER']" />`,
})
class CorteDePrueba {}

@Component({ template: '' })
class VoucherDePrueba {}

async function abrirEnLaRuta(url: string, estado?: Record<string, unknown>) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideLocationMocks(),
      provideRouter([
        { path: 'cortes/:corteId/vales', component: CorteDePrueba },
        { path: 'cortes/:corteId/vales/:transaccionId', component: VoucherDePrueba },
      ]),
    ],
  });
  const harness = await RouterTestingHarness.create();
  const router = TestBed.inject(Router);
  await router.navigateByUrl(url, { state: estado });
  harness.detectChanges();
  // Tras responder, la lista escribe la dirección en una promesa: se deja correr antes de esperar la navegación
  const estable = async (): Promise<void> => {
    await new Promise((resolver) => setTimeout(resolver));
    await harness.fixture.whenStable();
    harness.detectChanges();
  };
  return {
    harness,
    router,
    estable,
    http: TestBed.inject(HttpTestingController),
    historial: TestBed.inject(Location) as SpyLocation,
    elemento: harness.routeNativeElement as HTMLElement,
  };
}

function numeros(elemento: HTMLElement): HTMLButtonElement[] {
  return Array.from(elemento.querySelectorAll<HTMLButtonElement>('tbody .abre-detalle'));
}

/** El enlace a la página del vale, al pie de su vista rápida (N07). */
function enlaceAlDetalle(elemento: HTMLElement): HTMLAnchorElement {
  return elemento.querySelector('conc-panel-lateral a[href*="/vales/"]') as HTMLAnchorElement;
}

describe('TransaccionesDelCorte', () => {
  it('CP-051-02-2 pide la primera página por voucher ascendente y muestra cada voucher con su estado', async () => {
    const { http, estable, elemento } = await abrir();

    const primera = http.expectOne(delCorte);
    expect(primera.request.params.get('page')).toBe('0');
    expect(primera.request.params.get('size')).toBe('50');
    expect(primera.request.params.get('sort')).toBe('voucher,asc');
    expect(primera.request.params.has('estado')).toBe(false);
    primera.flush(UNA_PAGINA);
    await estable();

    const filas = elemento.querySelectorAll('tbody tr');
    expect(filas.length).toBe(2);
    expect(filas[0].textContent).toContain('004512');
    expect(filas[0].textContent).toContain('125,40');
    // La moneda, en el encabezado y no en cada fila (UXC-34)
    expect(elemento.querySelector('thead')?.textContent).toContain('Valor (USD)');
    expect(filas[0].textContent).toContain('Conciliado');
    expect(filas[1].textContent).toContain('Con error');
    expect(elemento.querySelector('caption')?.textContent).toContain('(2)');
  });

  it('CP-024-01-10 los filtros piden la página 0 con sus valores y la exportación lleva los mismos', async () => {
    const { fixture, http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();

    const filtros = (fixture.componentInstance as unknown as { filtros: FormGroup }).filtros;
    filtros.patchValue({ estados: ['CONCILIADA', 'NO_CUADRADA'], marca: 'DINERS', texto: ' 4512 ' });
    await new Promise((resolver) => setTimeout(resolver, 350));

    const filtrada = http.expectOne(delCorte);
    expect(filtrada.request.params.get('estado')).toBe('CONCILIADA,NO_CUADRADA');
    expect(filtrada.request.params.get('marca')).toBe('DINERS');
    expect(filtrada.request.params.get('q')).toBe('4512');
    expect(filtrada.request.params.get('page')).toBe('0');
    filtrada.flush({ ...UNA_PAGINA, content: [], totalElements: 0, totalPages: 0 });
    await estable();

    const vacio = elemento.querySelector('conc-estado-vacio') as HTMLElement;
    expect(vacio.querySelector('.titulo')?.textContent).toBe('Ningún vale coincide con los filtros');
    expect(vacio.querySelector('.detalle')?.textContent).toMatch(/^Estado «.+» · estado «.+» · búsqueda «4512» · marca «DINERS»$/);
    expect(vacio.textContent).toContain('Limpiar filtros');
    // La exportación pasa por la API con los mismos filtros y explica su error (UXQ-06)
    const descargar = vi.spyOn(TestBed.inject(DescargaArchivoService), 'descargar').mockResolvedValue(undefined);
    const exportar = Array.from(elemento.querySelectorAll('button')).find((candidato) =>
      candidato.textContent?.includes('Exportar a Excel'),
    ) as HTMLButtonElement;
    exportar.click();
    expect(descargar).toHaveBeenCalledWith(
      '/api/v1/cortes/7/transacciones/export.xlsx?estado=CONCILIADA,NO_CUADRADA&marca=DINERS&q=4512',
      'vales-del-corte.xlsx',
    );
  });

  it('CP-051-01-1 el detalle completo lleva a la página del voucher, por su id (SCR-007; AP-302)', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();

    // La fila no repite el enlace: el número abre la vista rápida y el detalle completo está en ella (N07)
    expect(elemento.querySelectorAll('tbody a').length).toBe(0);
    numeros(elemento)[1].click();
    await estable();
    expect(enlaceAlDetalle(elemento).getAttribute('href')).toBe('/cortes/7/vales/502');
    expect(enlaceAlDetalle(elemento).textContent).toContain('Abrir el detalle completo');
  });

  it('CP-051-02-3 con la lista en la dirección, pide esa página con esos filtros, ignora lo que no reconoce y, si la página ya no existe, muestra la última', async () => {
    const { http, estable, router, elemento } = await abrirEnLaRuta(
      '/cortes/7/vales?estado=CONCILIADA,INVENTADO&marca=DINERS&q=4512&sort=lote,asc&size=7&page=4',
    );

    const pedida = http.expectOne(delCorte);
    expect(pedida.request.params.get('estado')).toBe('CONCILIADA');
    expect(pedida.request.params.get('marca')).toBe('DINERS');
    expect(pedida.request.params.get('q')).toBe('4512');
    expect(pedida.request.params.get('sort')).toBe('lote,asc');
    expect(pedida.request.params.get('size')).toBe('50');
    expect(pedida.request.params.get('page')).toBe('4');
    pedida.flush({ ...UNA_PAGINA, content: [], page: 4, totalElements: 60, totalPages: 2 });
    await estable();

    const ultima = http.expectOne(delCorte);
    expect(ultima.request.params.get('page')).toBe('1');
    expect(ultima.request.params.get('marca')).toBe('DINERS');
    ultima.flush({ ...UNA_PAGINA, page: 1, totalElements: 60, totalPages: 2 });
    await estable();

    expect(router.url).toBe('/cortes/7/vales?estado=CONCILIADA&marca=DINERS&q=4512&sort=lote,asc&page=1');
    expect((elemento.querySelector('input') as HTMLInputElement).value).toBe('4512');
    expect(elemento.textContent).toContain('Página 2 de 2');
  });

  it('CP-051-02-4 cambiar la página o un filtro reemplaza la dirección, sin los valores por omisión ni entradas nuevas en el historial', async () => {
    const { harness, http, estable, router, historial, elemento } = await abrirEnLaRuta('/cortes/7/vales');
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, totalElements: 120, totalPages: 3 });
    await estable();
    expect(router.url).toBe('/cortes/7/vales');

    const siguiente = Array.from(elemento.querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Siguiente'),
    ) as HTMLButtonElement;
    siguiente.click();
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, page: 1, totalElements: 120, totalPages: 3 });
    await estable();
    expect(router.url).toBe('/cortes/7/vales?page=1');

    const lista = harness.routeDebugElement?.query(By.directive(TransaccionesDelCorte)).componentInstance as {
      filtros: FormGroup;
    };
    lista.filtros.patchValue({ marca: 'DINERS', tamano: 100 });
    await new Promise((resolver) => setTimeout(resolver, 350));
    const filtrada = http.expectOne(delCorte);
    expect(filtrada.request.params.get('page')).toBe('0');
    filtrada.flush(UNA_PAGINA);
    await estable();

    expect(router.url).toBe('/cortes/7/vales?marca=DINERS&size=100');
    expect(historial.urlChanges.filter((cambio) => !cambio.startsWith('replace: '))).toEqual(['/cortes/7/vales']);
  });

  it('CP-RNF070-262 la cabecera pide el orden al servidor, lo guarda en la dirección y vuelve a la página 1 (N08)', async () => {
    const { http, estable, router, elemento } = await abrirEnLaRuta('/cortes/7/vales?page=1');
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, page: 1, totalElements: 60, totalPages: 2 });
    await estable();
    const cabecera = (texto: string) =>
      Array.from(elemento.querySelectorAll('thead th')).find((th) => th.textContent?.trim() === texto) as HTMLElement;
    expect(cabecera('Vale').getAttribute('aria-sort')).toBe('ascending');
    expect(cabecera('Autorización').querySelector('button')).toBeNull();

    cabecera('Valor (USD)').querySelector('button')?.click();
    await new Promise((resolver) => setTimeout(resolver, 350));
    const pedida = http.expectOne(delCorte);
    expect(pedida.request.params.get('sort')).toBe('valorBruto,desc');
    expect(pedida.request.params.get('page')).toBe('0');
    pedida.flush(UNA_PAGINA);
    await estable();
    expect(router.url).toBe('/cortes/7/vales?sort=valorBruto,desc');
    expect(cabecera('Valor (USD)').getAttribute('aria-sort')).toBe('descending');
    expect(cabecera('Vale').hasAttribute('aria-sort')).toBe(false);
  });

  it('CP-051-02-5 al volver del detalle con «Volver al corte», el foco va al voucher visto; «Abrir el detalle completo» guarda la lista tal como está', async () => {
    const { http, estable, router, historial, elemento } = await abrirEnLaRuta('/cortes/7/vales?page=1', { enfocar: 502 });
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, page: 1, totalElements: 60, totalPages: 2 });
    await estable();

    expect(document.activeElement).toBe(numeros(elemento)[1]);

    numeros(elemento)[0].click();
    await estable();
    enlaceAlDetalle(elemento).click();
    await estable();
    expect(router.url).toBe('/cortes/7/vales/501');
    expect(historial.getState()).toEqual(expect.objectContaining({ volverA: '/cortes/7/vales?page=1' }));
  });

  it('CP-RNF070-237 el número del vale abre su vista rápida junto a la lista, con qué no coincide y «Abrir el detalle completo»; al cerrarla, el foco vuelve (UXM-23)', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();
    const numero = elemento.querySelector('tbody .abre-detalle') as HTMLButtonElement;
    expect(numero.getAttribute('aria-label')).toBe('004512: ver el vale junto a la lista');
    numero.focus();
    numero.click();
    await estable();
    http.expectOne('/api/v1/transacciones/501').flush({ title: 'Error' }, { status: 500, statusText: 'Error' });
    await estable();

    const panel = () => elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    const reintentar = Array.from(panel().querySelectorAll('button')).find((boton) =>
      boton.textContent?.includes('Volver a intentar'),
    ) as HTMLButtonElement;
    reintentar.click();
    await estable();
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE_501);
    await estable();
    expect(panel().querySelector('h2')?.textContent).toBe('004512');
    expect(elemento.querySelector('tbody tr')?.classList).toContain('elegida');
    expect(panel().querySelector('.distinto')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Fecha: 12-nov-2026 en el vale · 13-nov-2026 en el ERP, no coincide',
    );
    const enlaces = Array.from(panel().querySelectorAll('a'));
    expect(enlaces.map((enlace) => [enlace.textContent?.trim(), enlace.getAttribute('href')])).toEqual([
      ['Abrir el detalle completo', '/cortes/7/vales/501'],
      ['Confirmar o rechazar el cruce', '/cortes/7/cruces'],
    ]);

    (panel().querySelector('button[aria-label="Cerrar el vale"]') as HTMLButtonElement).click();
    await estable();
    expect(panel()).toBeNull();
    expect(document.activeElement).toBe(numero);
  });

  it('CP-RNF070-238 la densidad compacta se aplica a la tabla de vales y «Cómoda» la devuelve (UXM-11)', async () => {
    sessionStorage.clear();
    const { http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();
    const tabla = elemento.querySelector('table') as HTMLTableElement;
    const [comoda, compacta] = Array.from(elemento.querySelectorAll<HTMLButtonElement>('conc-densidad button'));
    expect(tabla.classList).not.toContain('tabla--compacta');
    compacta.click();
    await estable();
    expect(tabla.classList).toContain('tabla--compacta');
    comoda.click();
    await estable();
    expect(tabla.classList).not.toContain('tabla--compacta');
    sessionStorage.clear();
  });

  it('CP-RNF070-43 una columna sin ningún dato en la página no se muestra: sin documentos del ERP, no hay esa columna', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush(UNA_PAGINA);
    await estable();

    const cabeceras = Array.from(elemento.querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    expect(cabeceras).toContain('Marca');
    expect(cabeceras).not.toContain('Documento del ERP');
    const fila = elemento.querySelector('tbody tr') as HTMLTableRowElement;
    expect(fila.cells.length).toBe(cabeceras.length);
  });

  it('CP-RNF070-167 los filtros aplicados se ven como chips que se quitan uno a uno, «Limpiar filtros» deja el orden y las filas por página solo están en la paginación (F7, F26, AP-454)', async () => {
    const { fixture, http, estable, elemento } = await abrir();
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, totalElements: 120, totalPages: 3 });
    await estable();
    const filtros = (fixture.componentInstance as unknown as { filtros: FormGroup }).filtros;
    const chips = () => Array.from(elemento.querySelectorAll<HTMLButtonElement>('conc-filtros .aplicado'));

    // Las filas por página no son un filtro: solo en la paginación
    expect(Array.from(elemento.querySelectorAll('mat-label')).map((etiqueta) => etiqueta.textContent)).not.toContain('Por página');
    const tamano = elemento.querySelector('conc-paginacion select') as HTMLSelectElement;
    expect(Array.from(tamano.options).map((opcion) => opcion.value)).toEqual(['50', '100', '200']);

    filtros.patchValue({ estados: ['CONCILIADA'], marca: 'DINERS', texto: '4512', orden: 'lote,asc' });
    await new Promise((resolver) => setTimeout(resolver, 350));
    http.expectOne(delCorte).flush({ ...UNA_PAGINA, totalElements: 120, totalPages: 3 });
    await estable();
    expect(chips().map((chip) => chip.textContent?.trim())).toEqual([
      expect.stringMatching(/^Estado: .+$/),
      'Búsqueda: «4512»',
      'Marca: DINERS',
    ]);
    expect(chips()[2].getAttribute('aria-label')).toBe('Marca: DINERS, quitar este filtro');

    chips()[2].click();
    await new Promise((resolver) => setTimeout(resolver, 350));
    const sinMarca = http.expectOne(delCorte);
    expect(sinMarca.request.params.get('marca')).toBeNull();
    expect(sinMarca.request.params.get('estado')).toBe('CONCILIADA');
    sinMarca.flush({ ...UNA_PAGINA, totalElements: 120, totalPages: 3 });
    await estable();
    expect(chips()).toHaveLength(2);

    (elemento.querySelector('conc-filtros .limpiar') as HTMLButtonElement).click();
    await new Promise((resolver) => setTimeout(resolver, 350));
    const limpia = http.expectOne(delCorte);
    expect(limpia.request.params.get('estado')).toBeNull();
    expect(limpia.request.params.get('q')).toBeNull();
    expect(limpia.request.params.get('sort')).toBe('lote,asc');
    limpia.flush({ ...UNA_PAGINA, totalElements: 120, totalPages: 3 });
    await estable();
    expect(chips()).toHaveLength(0);

    tamano.value = '100';
    tamano.dispatchEvent(new Event('change'));
    await new Promise((resolver) => setTimeout(resolver, 350));
    expect(http.expectOne(delCorte).request.params.get('size')).toBe('100');
  });
});
