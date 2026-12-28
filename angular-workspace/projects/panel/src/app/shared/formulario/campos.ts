/** Los campos de un formulario, por orden de preferencia para el foco inicial. */
export const CAMPOS = ['input:not([type="hidden"]):not([disabled])', 'textarea:not([disabled])', 'mat-select', 'select'];
/** Los campos de texto cuyo contenido no se debe perder al cerrar. */
export const TEXTOS = ['textarea', 'input:not([type])', 'input[type="text"]', 'input[type="email"]', 'input[type="search"]', 'input[type="number"]'];

/**
 * Los campos no válidos tras enviar. Material no marca `aria-invalid` en un obligatorio vacío (lo dice `aria-required`):
 * su `mat-form-field` sí queda en estado de error. Un grupo de casillas no válido (`fieldset` con `aria-invalid`) lleva el
 * foco a su primera casilla, y una casilla o un grupo de opciones obligatorio sin marcar, a él (F12, AP-476).
 */
export const NO_VALIDOS = [
  '.mat-form-field-invalid input',
  '.mat-form-field-invalid textarea',
  '.mat-form-field-invalid mat-select',
  'fieldset[aria-invalid="true"] input',
  'mat-checkbox.ng-invalid.ng-touched input',
  'mat-radio-group.ng-invalid.ng-touched input',
  ':not(fieldset)[aria-invalid="true"]',
];
