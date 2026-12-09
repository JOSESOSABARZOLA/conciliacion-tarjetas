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
});
