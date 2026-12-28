import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { CorteActual } from './features/corte/corte-actual';
import { AUDITAN, CONSULTAN, conRol, conSesion, OPERAN } from './core/sesion/guardas';
import { confirmarSalida } from './core/marco/salida-confirmable';

/**
 * `/sobrantes?corteId=N`, la dirección de antes de los sobrantes de un corte, lleva a su pestaña del espacio del corte
 * con los demás parámetros (F16 de la crítica 2, AP-458). Sin corte, la lista de todos los sobrantes, como siempre.
 */
const sobrantesEnSuCorte: CanActivateFn = (ruta) => {
  const { corteId, ...resto } = ruta.queryParams;
  return typeof corteId === 'string' && /^\d{1,9}$/.test(corteId)
    ? inject(Router).createUrlTree(['/cortes', corteId, 'sobrantes'], { queryParams: resto })
    : true;
};

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: 'dashboard',
    title: 'Resumen',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/tablero/tablero').then((m) => m.Tablero),
  },
  {
    path: 'acceso',
    title: 'Entrar',
    data: { pantallaCompleta: true },
    loadComponent: () => import('./features/acceso/acceso').then((m) => m.Acceso),
  },
  {
    path: 'carga',
    data: { modulo: 'Insumos' },
    title: 'Carga de archivos',
    canActivate: [conRol(OPERAN)],
    canDeactivate: [confirmarSalida],
    loadComponent: () => import('./features/carga/carga').then((m) => m.Carga),
  },
  {
    path: 'ingesta',
    data: { modulo: 'Insumos', conPanel: true, datos: true },
    title: 'Archivos recibidos',
    canActivate: [conRol(CONSULTAN)],
    canDeactivate: [confirmarSalida],
    loadComponent: () => import('./features/ingesta/ingesta').then((m) => m.Ingesta),
  },
  // `/cortes` en lugar de `/corridas` (NAV-7, UXD-21; AP-425): la dirección antigua redirige, con sus parámetros
  {
    path: 'cortes',
    pathMatch: 'full',
    data: { modulo: 'Conciliación' },
    title: 'Cortes',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/corridas/corridas').then((m) => m.Corridas),
  },
  { path: 'corridas', pathMatch: 'full', redirectTo: ({ queryParams }) => inject(Router).createUrlTree(['/cortes'], { queryParams }) },
  // El espacio del corte (UXS-06; NAV-1, NAV-4): sus pantallas son pestañas que cuelgan de `/cortes/:corteId/…`
  {
    path: 'cortes/:corteId',
    data: { modulo: 'Conciliación' },
    canActivate: [conRol(CONSULTAN)],
    providers: [CorteActual],
    loadComponent: () => import('./features/corte/espacio-del-corte').then((m) => m.EspacioDelCorte),
    children: [
      {
        path: '',
        pathMatch: 'full',
        data: { datos: true, esElCorte: true },
        title: 'Corte',
        loadComponent: () => import('./features/corte/corte').then((m) => m.Corte),
      },
      {
        path: 'estado-cuenta',
        data: { datos: true },
        title: 'Estado de cuenta',
        canDeactivate: [confirmarSalida],
        loadComponent: () => import('./features/estado-cuenta/estado-cuenta').then((m) => m.EstadoCuenta),
      },
      {
        path: 'cruces',
        data: { datos: true },
        title: 'Cruces por confirmar',
        loadComponent: () => import('./features/cruces-propuestos/cruces-propuestos').then((m) => m.CrucesPropuestos),
      },
      {
        path: 'errores',
        data: { conPanel: true, datos: true },
        title: 'Errores',
        canDeactivate: [confirmarSalida],
        loadComponent: () => import('./features/errores/errores').then((m) => m.Errores),
      },
      {
        // Los sobrantes del corte, en su espacio (F16 de la crítica 2, AP-458); el corte llega de la ruta
        path: 'sobrantes',
        data: { datos: true },
        title: 'Sobrantes',
        loadComponent: () => import('./features/sobrantes/sobrantes').then((m) => m.Sobrantes),
      },
      {
        path: 'vales',
        data: { datos: true },
        title: 'Vales',
        loadComponent: () => import('./features/corte/vales').then((m) => m.ValesDelCorte),
      },
      {
        path: 'vales/:transaccionId',
        title: 'Detalle del vale',
        loadComponent: () => import('./features/voucher/detalle-de-voucher').then((m) => m.DetalleDeVoucher),
      },
      {
        // Quien opera, y el auditor en consulta (AP-417, AP-425)
        path: 'erp',
        data: { modulo: 'Salidas' },
        title: 'Archivo para el ERP',
        canActivate: [conRol([...OPERAN, 'AUDITOR'])],
        loadComponent: () => import('./features/exportacion/exportacion').then((m) => m.Exportacion),
      },
      {
        path: 'exportables',
        data: { modulo: 'Salidas' },
        // «Reportes» desde N13; la dirección no cambia, para no romper enlaces
        title: 'Reportes',
        loadComponent: () => import('./features/exportables/exportables').then((m) => m.Exportables),
      },
      // Las direcciones de antes dentro del corte
      { path: 'cruces-propuestos', redirectTo: 'cruces' },
      { path: 'vouchers/:transaccionId', redirectTo: 'vales/:transaccionId' },
    ],
  },
  // Las direcciones de antes fuera del corte, con sus parámetros (`?rastro=` en errores)
  {
    path: 'errores/:corteId',
    redirectTo: ({ params, queryParams }) => inject(Router).createUrlTree(['/cortes', params['corteId'], 'errores'], { queryParams }),
  },
  {
    path: 'exportacion/:corteId',
    redirectTo: ({ params, queryParams }) => inject(Router).createUrlTree(['/cortes', params['corteId'], 'erp'], { queryParams }),
  },
  {
    path: 'sobrantes',
    data: { modulo: 'Conciliación' },
    title: 'Sobrantes',
    canActivate: [conRol(CONSULTAN), sobrantesEnSuCorte],
    loadComponent: () => import('./features/sobrantes/sobrantes').then((m) => m.Sobrantes),
  },
  {
    path: 'historico',
    data: { modulo: 'Salidas', datos: true },
    title: 'Histórico',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/historico/historico').then((m) => m.Historico),
  },
  {
    path: 'auditoria',
    data: { modulo: 'Salidas', conPanel: true, datos: true },
    title: 'Auditoría',
    canActivate: [conRol(AUDITAN)],
    loadComponent: () => import('./features/auditoria/auditoria').then((m) => m.Auditoria),
  },
  {
    path: 'bank-packs',
    data: { modulo: 'Configuración' },
    title: 'Reglas por liquidador',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/reglas/reglas').then((m) => m.Reglas),
  },
  {
    path: 'bank-packs/:bancoId',
    data: { modulo: 'Configuración' },
    title: 'Reglas por liquidador',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/reglas/reglas').then((m) => m.Reglas),
  },
  {
    // Cambiar la propia contraseña (OPA-094; DEC-075): obligatorio con una contraseña temporal
    path: 'cambiar-clave',
    title: 'Cambiar la contraseña',
    data: { pantallaCompleta: true },
    canActivate: [conSesion],
    loadComponent: () => import('./features/cambio-de-clave/cambio-de-clave').then((m) => m.CambioDeClave),
  },
  {
    // SCR-020: los usuarios, solo el administrador (DEC-075)
    path: 'usuarios',
    data: { modulo: 'Configuración' },
    title: 'Usuarios',
    canActivate: [conRol(['ADMIN'])],
    loadComponent: () => import('./features/usuarios/usuarios').then((m) => m.Usuarios),
  },
  {
    path: 'sin-acceso',
    title: 'Acceso denegado',
    loadComponent: () => import('./features/sin-acceso/sin-acceso').then((m) => m.SinAcceso),
  },
  {
    path: '**',
    title: 'Página no encontrada',
    loadComponent: () => import('./features/no-encontrada/no-encontrada').then((m) => m.NoEncontrada),
  },
];
