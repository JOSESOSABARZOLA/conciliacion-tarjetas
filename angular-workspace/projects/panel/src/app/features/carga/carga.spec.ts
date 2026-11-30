import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Carga } from './carga';

describe('Carga', () => {
  it('al enviar el formulario sin archivo, lo dice en la pantalla en lugar de recargarla', async () => {
    await TestBed.configureTestingModule({
      imports: [Carga],
      providers: [provideHttpClient(), provideHttpClientTesting()],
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
});
