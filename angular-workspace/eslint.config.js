// @ts-check
// Reglas de ng lint del panel (R-10; TSK-006, AP-168). Detalle: docs/arquitectura/reglas.md.
// Una excepción va en el sitio exacto, con su motivo:
//   // eslint-disable-next-line <regla> -- <motivo>
// y la aprueba el revisor. Las excepciones que ya no hacen falta son error.
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

const SIN_RECALCULO = 'R-10: el panel no recalcula cifras; los importes llegan como texto del backend y solo se formatean.';

module.exports = defineConfig(
  {
    linterOptions: {
      reportUnusedDisableDirectives: 'error',
    },
  },
  {
    files: ['**/*.ts'],
    extends: [tseslint.configs.recommended, angular.configs.tsRecommended],
    processor: angular.processInlineTemplates,
    rules: {
      '@angular-eslint/component-selector': ['error', { type: 'element', prefix: 'conc', style: 'kebab-case' }],
      '@angular-eslint/directive-selector': ['error', { type: 'attribute', prefix: 'conc', style: 'camelCase' }],
      '@typescript-eslint/no-explicit-any': 'error',
      'no-restricted-globals': ['error', { name: 'parseFloat', message: SIN_RECALCULO }],
      'no-restricted-properties': ['error', { object: 'Number', property: 'parseFloat', message: SIN_RECALCULO }],
    },
  },
  // Reglas de dependencia del panel (angular-workspace/CLAUDE.md; UX-04 UXT-10, UXD-26): shared no usa features ni los
  // clientes de la API (sí los tipos del contrato, con `import type`), y core no usa features.
  {
    files: ['projects/panel/src/app/shared/**/*.ts'],
    rules: {
      '@typescript-eslint/no-restricted-imports': [
        'error',
        {
          patterns: [
            { group: ['**/features/**'], message: 'shared no usa features: lo que usan dos o más funcionalidades no depende de ninguna.' },
            {
              group: ['**/core/api/**'],
              allowTypeImports: true,
              message: 'shared no llama a la API: recibe los datos por input(). Los tipos del contrato, con «import type».',
            },
          ],
        },
      ],
    },
  },
  {
    files: ['projects/panel/src/app/core/**/*.ts'],
    rules: {
      '@typescript-eslint/no-restricted-imports': [
        'error',
        { patterns: [{ group: ['**/features/**'], message: 'core no usa features: es una sola instancia para toda la aplicación.' }] },
      ],
    },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
  },
);
