import { Routes } from '@angular/router';
import { AUDITAN, CONSULTAN, conRol, OPERAN } from './core/sesion/guardas';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: 'dashboard',
    title: 'Inicio',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/tablero/tablero').then((m) => m.Tablero),
  },
  {
    path: 'acceso',
    title: 'Acceso de prueba',
    loadComponent: () => import('./features/acceso/acceso').then((m) => m.Acceso),
  },
  {
    path: 'carga',
    title: 'Carga de archivos',
    canActivate: [conRol(OPERAN)],
    loadComponent: () => import('./features/carga/carga').then((m) => m.Carga),
  },
  {
    path: 'ingesta',
    title: 'Archivos recibidos',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/ingesta/ingesta').then((m) => m.Ingesta),
  },
  {
    path: 'corridas',
    title: 'Cortes y corridas',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/corridas/corridas').then((m) => m.Corridas),
  },
  {
    path: 'cortes/:corteId',
    title: 'Corte',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/corte/corte').then((m) => m.Corte),
  },
  {
    path: 'cortes/:corteId/estado-cuenta',
    title: 'Estado de cuenta del corte',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/estado-cuenta/estado-cuenta').then((m) => m.EstadoCuenta),
  },
  {
    path: 'cortes/:corteId/exportables',
    title: 'Exportables del corte',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/exportables/exportables').then((m) => m.Exportables),
  },
  {
    path: 'errores/:corteId',
    title: 'Errores del corte',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/errores/errores').then((m) => m.Errores),
  },
  {
    path: 'sobrantes',
    title: 'Sobrantes',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/sobrantes/sobrantes').then((m) => m.Sobrantes),
  },
  {
    path: 'exportacion/:corteId',
    title: 'Archivo para el ERP',
    canActivate: [conRol(OPERAN)],
    loadComponent: () => import('./features/exportacion/exportacion').then((m) => m.Exportacion),
  },
  {
    path: 'historico',
    title: 'Histórico',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/historico/historico').then((m) => m.Historico),
  },
  {
    path: 'auditoria',
    title: 'Auditoría',
    canActivate: [conRol(AUDITAN)],
    loadComponent: () => import('./features/auditoria/auditoria').then((m) => m.Auditoria),
  },
  {
    path: 'bank-packs',
    title: 'Reglas por liquidador',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/reglas/reglas').then((m) => m.Reglas),
  },
  {
    path: 'bank-packs/:bancoId',
    title: 'Reglas por liquidador',
    canActivate: [conRol(CONSULTAN)],
    loadComponent: () => import('./features/reglas/reglas').then((m) => m.Reglas),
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
