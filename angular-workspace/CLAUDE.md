# Panel de conciliación

Contexto adicional al `CLAUDE.md` del repositorio, que también rige aquí.

## Contexto

Panel web para cuatro roles: analista de conciliación, contadora, auditor y administrador. **Muestra las cifras que calcula el backend: nunca las recalcula.**

## Arquitectura

- `projects/panel/src/app/`: `core/` (una instancia por aplicación: sesión, HTTP, clientes de la API, avance, descargas, avisos, marco), `shared/` (lo que usan dos o más funcionalidades) y `features/` (una carpeta por funcionalidad).
- Dependencias: `features` usa `core` y `shared`; `shared` no usa `features` ni `core/api`; una funcionalidad no importa otra.
- Rutas con carga diferida por funcionalidad y guardas de rol; estado con signals.
- Mismo origen que la API: el panel llama a la ruta relativa `/api/v1`; en desarrollo, con el proxy de `ng serve`.

## Tecnologías

Angular 22 con componentes independientes, Angular Material y Angular CDK en la misma versión que Angular (DEC-062), RxJS, TypeScript estricto, Vitest para las pruebas unitarias y Playwright para las de punta a punta. Node.js 24 LTS.

## Convenciones

- Archivos en minúsculas con guiones; los sufijos de archivo y de clase, los que genera el CLI de la versión instalada, sin mezclar estilos.
- Prefijo de selector `conc`. Textos en español de Ecuador (`es-EC`), con tildes.
- Clientes de la API: `<Recurso>Api`, uno por recurso.

## Reglas de código

- TypeScript estricto; un `any` explícito necesita su justificación y la aprobación del revisor.
- Importes como texto, tal como llegan del contrato; se formatean, no se calculan.
- Los tipos del contrato se generan de `contrato/` y no se editan a mano.

## Pruebas

`*.spec.ts` junto al archivo que prueban; de punta a punta, en `e2e/pruebas/`, con el identificador del caso en el título. Accesibilidad según WCAG 2.2 AA.

## Seguridad

Sin secretos ni direcciones de servidores en el panel; token contra falsificación de peticiones; las guardas de rol no sustituyen a los permisos del servidor.

## Restricciones

El panel no cambia el contrato: lo propone en una solicitud de cambio de `contrato/`. Una dependencia nueva de npm necesita aprobación.

## Flujo de trabajo

El del `CLAUDE.md` del repositorio.

## Criterios de aprobación

Los del repositorio, y además: **la cifra que muestra el panel es la del backend**, comprobado en la prueba de punta a punta.
