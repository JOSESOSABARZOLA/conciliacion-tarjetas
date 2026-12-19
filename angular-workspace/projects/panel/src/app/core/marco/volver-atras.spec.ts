import { Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router, RouteReuseStrategy } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { VolverAtras } from './volver-atras';

let creadas = 0;

@Component({ template: '{{ texto }}' })
class Lista {
  /** Lo que la pantalla lee de la dirección al abrirse, como las listas del panel. */
  readonly texto = inject(ActivatedRoute).snapshot.queryParamMap.get('texto');
  constructor() {
    creadas++;
  }
}

describe('VolverAtras (UXV-12)', () => {
  beforeEach(() => {
    creadas = 0;
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: 'lista', component: Lista }]), { provide: RouteReuseStrategy, useExisting: VolverAtras }],
    });
  });

  it('CP-RNF070-142 dentro de la aplicación reutiliza la pantalla; con «Atrás» la vuelve a crear con los filtros de la dirección', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/lista?texto=uno');
    await harness.navigateByUrl('/lista?texto=dos');
    expect(creadas).toBe(1);

    // «Atrás»: el router navega con el disparador popstate
    const router = TestBed.inject(Router);
    const espia = vi.spyOn(router, 'currentNavigation').mockReturnValue({ trigger: 'popstate' } as never);
    await router.navigateByUrl('/lista?texto=uno');
    espia.mockRestore();
    harness.detectChanges();
    expect(creadas).toBe(2);
    expect(harness.routeNativeElement?.textContent).toBe('uno');
  });
});
