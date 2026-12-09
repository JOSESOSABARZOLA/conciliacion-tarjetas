import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FormControl } from '@angular/forms';
import { Banco } from '../../core/api/contrato';
import { Carga } from './carga';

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

    expect(componente.banco.value).toBe(1);
    componente.tipo.setValue('ESTADO_CUENTA');
    fixture.detectChanges();

    expect(componente.bancosDelTipo().map((banco) => banco.codigo)).toEqual(['pichincha']);
    expect(componente.banco.value).toBe(8);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Banco receptor');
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
      '3Archivo',
    ]);

    (elemento.querySelectorAll<HTMLInputElement>('input[type="radio"]')[1]).click();
    fixture.detectChanges();
    expect(Array.from(elemento.querySelectorAll('.leyenda')).map((l) => l.textContent?.trim())).toEqual([
      '1Tipo de archivo',
      '2Archivo',
    ]);
    expect(elemento.querySelector('.opcion.elegida')?.textContent).toContain('Cuentas por cobrar');
  });
});
