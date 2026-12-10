/** Cómo se dice en pantalla cada dato con que se cruzan un vale y una cuenta por cobrar. */
const DATOS: Record<string, string> = {
  lote: 'lote',
  voucher: 'número de vale',
  autorizacion: 'autorización',
  referencia: 'referencia',
  valor_total: 'valor',
  valor: 'valor',
  fecha_vale: 'fecha',
  fecha: 'fecha',
};

/** Un dato en palabras: «autorizacion» es «autorización»; uno que no se conoce, con espacios. */
export function datoEnPalabras(dato: string): string {
  return DATOS[dato] ?? dato.replace('_', ' ');
}

/** Los datos en palabras, con comas y una «y» antes del último: «autorización, fecha y valor». */
export function datosEnPalabras(datos: string[]): string {
  const nombres = datos.map(datoEnPalabras);
  return nombres.length < 2 ? nombres.join('') : `${nombres.slice(0, -1).join(', ')} y ${nombres[nombres.length - 1]}`;
}
