# Panel de conciliación

Espacio de trabajo de Angular 22 con la aplicación `panel` (`projects/panel/`), prefijo de selector `conc`.

```bash
npm ci                                  # dependencias exactas del archivo de bloqueo
npx ng serve                            # servidor de desarrollo
npx ng build --configuration production
npx ng test --watch=false               # pruebas unitarias (Vitest)
```

Requiere Node.js 24 LTS. Las reglas del panel están en [CLAUDE.md](CLAUDE.md) y en la documentación técnica del repositorio.
