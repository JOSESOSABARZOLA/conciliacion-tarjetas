import { inject, Injectable, Injector } from '@angular/core';
import { ActivatedRouteSnapshot, BaseRouteReuseStrategy, Router } from '@angular/router';

/**
 * «Atrás» y «Adelante» devuelven la pantalla a lo que dice la dirección (UXV-12; UXD-24). Las pantallas leen sus filtros,
 * su página y lo abierto de la dirección al abrirse; si solo cambian esos parámetros, Angular reutiliza la pantalla y
 * seguiría mostrando lo de antes. Por eso, al navegar con el historial del navegador, la pantalla de destino (la hoja de
 * la ruta) se vuelve a crear cuando cambian sus parámetros. Las pantallas que la contienen, como el espacio del corte,
 * se reutilizan; y la navegación dentro de la aplicación no cambia.
 */
@Injectable({ providedIn: 'root' })
export class VolverAtras extends BaseRouteReuseStrategy {
  // El router depende de esta estrategia: se pide al usarlo, no al crearla
  private readonly inyector = inject(Injector);

  override shouldReuseRoute(futura: ActivatedRouteSnapshot, actual: ActivatedRouteSnapshot): boolean {
    const reutilizar = super.shouldReuseRoute(futura, actual);
    if (!reutilizar || futura.firstChild !== null || futura.component === null) {
      return reutilizar;
    }
    const conElHistorial = this.inyector.get(Router).currentNavigation()?.trigger === 'popstate';
    return !(conElHistorial && !mismosParametros(futura, actual));
  }
}

function mismosParametros(una: ActivatedRouteSnapshot, otra: ActivatedRouteSnapshot): boolean {
  const a = una.queryParamMap;
  const b = otra.queryParamMap;
  const claves = new Set([...a.keys, ...b.keys]);
  return [...claves].every((clave) => a.getAll(clave).join('\u0000') === b.getAll(clave).join('\u0000'));
}
