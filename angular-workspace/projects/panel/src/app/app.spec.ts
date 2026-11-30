import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  it('muestra siempre el aviso de datos y formatos provisionales (DEC-059 p. 4)', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const aviso = (fixture.nativeElement as HTMLElement).querySelector('conc-aviso-provisional');
    expect(aviso?.textContent).toContain('Datos sintéticos y formatos provisionales');
    TestBed.inject(HttpTestingController).verify();
  });
});
