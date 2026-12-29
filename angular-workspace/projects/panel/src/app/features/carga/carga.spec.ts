import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FormControl } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { Banco } from '../../core/api/contrato';
import { Avisos } from '../../core/avisos/avisos';
import { Carga } from './carga';

/** Datos sintéticos. */
const DINERS: Banco = { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] };
const SIN_RECIENTES = { content: [], page: 0, size: 5, totalElements: 0, totalPages: 0 };

/** La pantalla con un archivo elegido y la carga ya enviada, con la petición a la vista para guiar su avance. */
async function cargaEnviada(respuestaDelDialogo: unknown = null) {
  const exito = vi.fn();
  const abrir = vi.fn(() => ({ afterClosed: () => of(respuestaDelDialogo) }));
  await TestBed.configureTestingModule({
    imports: [Carga],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Avisos, useValue: { exito } },
      { provide: MatDialog, useValue: { open: abrir, openDialogs: [] } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Carga);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([DINERS]);
  const recientes = (peticion: { url: string; method: string }) => peticion.url === '/api/v1/archivos' && peticion.method === 'GET';
  http.expectOne(recientes).flush(SIN_RECIENTES);
  await fixture.whenStable();
  const componente = fixture.componentInstance as unknown as {
    banco: FormControl<number | null>;
    elegidos: { set(archivos: File[]): void };
    puedeSalir(): Promise<boolean>;
  };
  componente.banco.setValue(DINERS.id);
  componente.elegidos.set([new File(['x'.repeat(1000)], 'liquidacion-sintetica.zip')]);
  fixture.detectChanges();
  const elemento = fixture.nativeElement as HTMLElement;
  elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
  fixture.detectChanges();
  const peticion = http.expectOne((p) => p.url === '/api/v1/archivos' && p.method === 'POST');
  const avanzar = (loaded: number) => {
    peticion.event({ type: HttpEventType.UploadProgress, loaded, total: 1000 });
    fixture.detectChanges();
  };
  return { fixture, elemento, http, recientes, peticion, avanzar, componente, exito, abrir };
}

function boton(elemento: HTMLElement, texto: string): HTMLButtonElement | undefined {
  return Array.from(elemento.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent?.trim() === texto);
}

describe('Carga', () => {
  it('al enviar el formulario sin archivo, lo dice en la pantalla en lugar de recargarla', async () => {
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [
        provideRouter([]),provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Carga);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/bancos').flush([]);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    const envio = new Event('submit', { cancelable: true });
    elemento.querySelector('form')?.dispatchEvent(envio);
    await fixture.whenStable();

    expect(envio.defaultPrevented).toBe(true);
    expect(elemento.textContent).toContain('Elija un archivo.');
  });

  it('CP-041-01-3 el estado de cuenta se carga eligiendo el banco receptor, no un liquidador', async () => {
    const bancos: Banco[] = [
      { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
      { id: 8, codigo: 'pichincha', nombre: 'Banco Pichincha', esAdquirente: false, esReceptor: true, marcas: [] },
    ];
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [
        provideRouter([]),provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Carga);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/bancos').flush(bancos);
    await fixture.whenStable();
    const componente = fixture.componentInstance as unknown as {
      tipo: FormControl<string>;
      banco: FormControl<number | null>;
      bancosDelTipo(): Banco[];
    };

    // Sin ninguno elegido por la pantalla (F48 del cierre)
    expect(componente.banco.value).toBeNull();
    componente.banco.setValue(1);
    componente.tipo.setValue('ESTADO_CUENTA');
    fixture.detectChanges();

    expect(componente.bancosDelTipo().map((banco) => banco.codigo)).toEqual(['pichincha']);
    expect(componente.banco.value).toBeNull();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Banco receptor');
  });

  it('CP-RNF070-318 sin liquidador elegido no se sube nada y se dice junto a su campo; las cuentas por cobrar no lo piden (F48)', async () => {
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Carga);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([DINERS]);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const componente = fixture.componentInstance as unknown as {
      tipo: FormControl<string>;
      elegidos: { set(archivos: File[]): void };
    };
    const esLaSubida = (p: { url: string; method: string }) => p.url === '/api/v1/archivos' && p.method === 'POST';
    const enviar = () => {
      elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
      fixture.detectChanges();
    };
    componente.elegidos.set([new File(['x'], 'liquidacion-sintetica.zip')]);
    enviar();
    expect(elemento.querySelector('.campo-banco mat-error')?.textContent).toContain('Elija el liquidador: es obligatorio.');
    http.expectNone(esLaSubida);

    componente.tipo.setValue('PARTIDAS_ABIERTAS_ERP');
    enviar();
    expect((http.expectOne(esLaSubida).request.body as FormData).has('bancoId')).toBe(false);
  });

  it('CP-RNF070-32 al lado del formulario están las últimas cargas, con su estado en palabras; el reporte del ERP no pide liquidador', async () => {
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Carga);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([]);
    http.expectOne((peticion) => peticion.url === '/api/v1/archivos' && peticion.params.get('size') === '5').flush({
      content: [
        { id: 3, nombreOriginal: 'entrega-sintetica.zip', estado: 'RECHAZADO', recibidoAt: '2026-12-02T09:12:00-05:00' },
      ],
      page: 0,
      size: 5,
      totalElements: 1,
      totalPages: 1,
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    const recientes = elemento.querySelector('aside[aria-labelledby="titulo-recientes"]');
    expect(recientes?.textContent).toContain('entrega-sintetica.zip');
    expect(recientes?.textContent).toContain('Rechazado ·');
    expect(Array.from(elemento.querySelectorAll('.leyenda')).map((l) => l.textContent?.trim())).toEqual([
      '1Tipo de archivo',
      '2Liquidador',
      '3Archivos',
    ]);

    (elemento.querySelectorAll<HTMLInputElement>('input[type="radio"]')[1]).click();
    fixture.detectChanges();
    expect(Array.from(elemento.querySelectorAll('.leyenda')).map((l) => l.textContent?.trim())).toEqual([
      '1Tipo de archivo',
      '2Archivo',
    ]);
    expect(elemento.querySelector('.opcion.elegida')?.textContent).toContain('Cuentas por cobrar');
  });

  it('CP-015-04-6 varias liquidaciones se suben de una en una con el mismo proceso y se muestra el resultado de cada una (AP-369)', async () => {
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Carga);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([DINERS]);
    const recientes = (peticion: { url: string; method: string }) => peticion.url === '/api/v1/archivos' && peticion.method === 'GET';
    http.expectOne(recientes).flush(SIN_RECIENTES);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect((elemento.querySelector('input[type="file"]') as HTMLInputElement).multiple).toBe(true);
    const componente = fixture.componentInstance as unknown as {
      banco: FormControl<number | null>;
      elegidos: { set(archivos: File[]): void };
    };
    componente.banco.setValue(DINERS.id);
    componente.elegidos.set([new File(['uno'], 'semana-1.zip'), new File(['dos'], 'semana-2.zip')]);
    fixture.detectChanges();
    expect(elemento.textContent).toContain('2 archivos: se cargan de uno en uno y van a un solo corte.');

    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    const primera = http.expectOne((p) => p.url === '/api/v1/archivos' && p.method === 'POST');
    const proceso = (primera.request.body as FormData).get('proceso');
    expect(proceso).toMatch(/^[0-9a-f-]{36}$/);
    expect(elemento.textContent).toContain('semana-1.zip (1 de 2)');
    http.expectNone((p) => p.url === '/api/v1/archivos' && p.method === 'POST');
    primera.flush({ id: 10, estado: 'VALIDADO', totalRegistros: 3, totalMonto: '30.00', rechazados: [] }, { status: 201, statusText: 'Created' });
    fixture.detectChanges();

    const segunda = http.expectOne((p) => p.url === '/api/v1/archivos' && p.method === 'POST');
    expect((segunda.request.body as FormData).get('proceso')).toBe(proceso);
    expect((segunda.request.body as FormData).get('archivo')).toEqual(expect.objectContaining({ name: 'semana-2.zip' }));
    segunda.flush({ estado: 'RECHAZADO', quePaso: 'Archivo rechazado', porQue: 'El corte ya tiene corridas', queHacer: 'Cárguelo solo', rechazados: [{ id: 21, nombre: 'semana-2-visa.xls', motivo: 'Ya tiene corridas' }] });
    fixture.detectChanges();
    http.expectOne(recientes).flush(SIN_RECIENTES);
    await fixture.whenStable();

    expect(elemento.textContent).toContain('Proceso de carga: 2 archivos');
    expect(elemento.textContent).toContain('Recibido y validado');
    expect(elemento.textContent).toContain('Rechazado: El corte ya tiene corridas');
    expect(elemento.querySelector('.alerta--peligro conc-archivos-rechazados')?.textContent).toContain('semana-2-visa.xls');
  });

  it('CP-RNF070-60 mientras sube, el formulario queda quieto con «Cargando…»; cancelar aborta la subida y lo dice', async () => {
    const { fixture, elemento, peticion, avanzar, exito } = await cargaEnviada();
    avanzar(420);

    expect(elemento.querySelector('conc-avance-de-la-carga')?.textContent).toContain('Subiendo… 42 %');
    expect(elemento.querySelector('.elegido')).toBeNull();
    // El botón conserva el foco mientras sube (UXK-12): deshabilitado para el lector de pantalla, no para el foco
    expect(boton(elemento, 'Cargando…')?.getAttribute('aria-disabled')).toBe('true');
    expect(boton(elemento, 'Elegir archivos')?.disabled).toBe(true);
    expect(Array.from(elemento.querySelectorAll<HTMLInputElement>('input[type="radio"]')).every((r) => r.disabled)).toBe(true);
    expect(elemento.querySelector('.zona')?.classList).toContain('deshabilitada');

    boton(elemento, 'Cancelar la carga')?.click();
    fixture.detectChanges();

    expect(peticion.cancelled).toBe(true);
    expect(exito).toHaveBeenCalledWith('Carga cancelada: el archivo no se procesó.');
    expect(elemento.querySelector('conc-avance-de-la-carga')).toBeNull();
    expect(elemento.querySelector('.elegido')?.textContent).toContain('liquidacion-sintetica.zip');
    expect(boton(elemento, 'Cargar y validar')?.disabled).toBe(false);
    expect(Array.from(elemento.querySelectorAll<HTMLInputElement>('input[type="radio"]')).some((r) => r.disabled)).toBe(false);
  });

  it('CP-RNF070-61 mientras valida no se puede cancelar y lo dice; al terminar, el resultado reemplaza a la barra', async () => {
    const { fixture, elemento, http, recientes, peticion, avanzar } = await cargaEnviada();
    avanzar(1000);

    expect(boton(elemento, 'Cancelar la carga')).toBeUndefined();
    expect(elemento.querySelector('.pie')?.textContent).toContain(
      'Ya no se puede cancelar: el servidor recibió el archivo y lo está validando.',
    );
    expect(elemento.querySelector('conc-avance-de-la-carga')?.textContent).toContain('Validando el archivo en el servidor…');
    expect(elemento.querySelector('conc-avance-de-la-carga')?.textContent).toContain('No cierre esta pantalla.');

    peticion.flush({ id: 9, estado: 'VALIDADO', totalRegistros: 120, totalMonto: '1520.30', rechazados: [] }, { status: 201, statusText: 'Created' });
    http.expectOne(recientes).flush(SIN_RECIENTES);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(elemento.querySelector('conc-avance-de-la-carga')).toBeNull();
    expect(elemento.querySelector('.alerta--exito')?.textContent).toContain('Archivo recibido y validado');
    expect(boton(elemento, 'Cargar y validar')?.disabled).toBe(false);
  });

  it('CP-003-03-7 una entrega aceptada con un archivo rechazado lo dice en rojo, con su motivo, y no como un éxito (AP-407)', async () => {
    const { fixture, elemento, http, recientes, peticion } = await cargaEnviada();

    peticion.flush(
      {
        id: 11,
        estado: 'VALIDADO',
        totalRegistros: 120,
        totalMonto: '1520.30',
        rechazados: [{ id: 13, nombre: 'sintetico-visa.xls', motivo: 'El total de un bloque no cuadra con su detalle' }],
      },
      { status: 201, statusText: 'Created' },
    );
    http.expectOne(recientes).flush(SIN_RECIENTES);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(elemento.querySelector('.alerta--exito')).toBeNull();
    const resultado = elemento.querySelector('.alerta--peligro');
    expect(resultado?.querySelector('.titulo')?.textContent).toBe('Entrega recibida, pero 1 de sus archivos se rechazó');
    const aviso = resultado?.querySelector('conc-archivos-rechazados [role="alert"]');
    expect(aviso?.textContent).toContain('El corte queda incompleto');
    expect(aviso?.textContent).toContain('sintetico-visa.xls');
    expect(aviso?.textContent).toContain('El total de un bloque no cuadra con su detalle');
    expect(aviso?.querySelector('a')?.getAttribute('href')).toBe('/ingesta');
  });

  it('CP-RNF070-62 salir a media carga pide confirmarlo, con lo que pasará en cada fase; sin carga, sale sin preguntar', async () => {
    const { componente, avanzar, abrir, peticion } = await cargaEnviada(true);

    expect(await componente.puedeSalir()).toBe(true);
    expect(abrir).toHaveBeenLastCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({ titulo: '¿Salir y cancelar la carga?', destructiva: true }),
      }),
    );

    avanzar(1000);
    expect(await componente.puedeSalir()).toBe(true);
    expect(abrir).toHaveBeenLastCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({
          titulo: '¿Salir mientras se valida el archivo?',
          consecuencia: expect.stringContaining('seguirá con él aunque salga'),
        }),
      }),
    );

    peticion.flush({ estado: 'DUPLICADO', archivoOriginalId: 3, cargadoAt: '2026-12-01T10:00:00-05:00' });
    abrir.mockClear();
    expect(await componente.puedeSalir()).toBe(true);
    expect(abrir).not.toHaveBeenCalled();
  });

  it('CP-RNF070-63 si se responde que no al salir, la pantalla se queda con su carga', async () => {
    const { componente, elemento } = await cargaEnviada(null);
    expect(await componente.puedeSalir()).toBe(false);
    expect(elemento.querySelector('conc-avance-de-la-carga')).not.toBeNull();
  });
});

