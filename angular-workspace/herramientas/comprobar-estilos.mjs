#!/usr/bin/env node
// Comprueba el sistema de diseño en el código (UX-02; AP-418, AP-422), sin dependencias: `npm run estilos`.
//   1. Ningún componente lleva un color suelto: solo los tokens de projects/panel/src/estilos (UXV-05).
//   2. Los pares de texto y fondo de los tokens cumplen 4,5:1, y las barras y el foco 3:1 (WCAG 2.2 AA, UXV-19).
//   3. El tema de Material usa los mismos colores que los tokens.
//   4. Ningún texto en px (UXA-11) ni punto de corte escrito a mano: los de estilos/_puntos-de-corte.scss (UXD-15).
//   5. Ningún color ni tipo de Material en los componentes (UXM-03), ningún tamaño de letra ni interlínea escritos a mano
//      (UXM-08), ningún peso ni espaciado entre letras escritos a mano (N02) y ningún margen, relleno ni hueco fuera de los tokens de espacio (UXM-09; UX-08, AP-471).
// Es un script de Node y no una prueba de Vitest porque las pruebas del panel no tienen los tipos de Node, y añadirlos
// sería una dependencia nueva. Sale con 1 y la lista de lo que falla.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const RAIZ = join(dirname(fileURLToPath(import.meta.url)), '..');
const SRC = join(RAIZ, 'projects/panel/src');
const ESTILOS = join(SRC, 'estilos');
const APP = join(SRC, 'app');
const fallos = [];

function archivos(carpeta) {
  return readdirSync(carpeta).flatMap((nombre) => {
    const ruta = join(carpeta, nombre);
    if (statSync(ruta).isDirectory()) return archivos(ruta);
    return /\.(ts|scss)$/.test(nombre) && !nombre.endsWith('.spec.ts') ? [ruta] : [];
  });
}

/** Los estilos de un archivo: un `.scss` entero o el bloque `styles:` de un componente. En una plantilla, «#12» es texto. */
function estilosDe(ruta) {
  const texto = readFileSync(ruta, 'utf8');
  return ruta.endsWith('.scss') ? texto : (texto.match(/styles:\s*`([^`]*)`/)?.[1] ?? '');
}

// 1. Colores sueltos, textos en px y puntos de corte escritos a mano
for (const ruta of archivos(APP)) {
  const estilos = estilosDe(ruta);
  const colores = estilos.match(/#[0-9a-fA-F]{3,8}\b|\brgba?\(/g) ?? [];
  if (colores.length > 0) fallos.push(`Color suelto en ${relative(RAIZ, ruta)}: ${colores.join(', ')}`);
}
for (const ruta of [...archivos(APP), ...archivos(ESTILOS)]) {
  if (ruta.endsWith('_puntos-de-corte.scss')) continue;
  const estilos = estilosDe(ruta);
  // El texto en rem, para que respete el tamaño de letra del navegador (UXA-11; 1.4.4)
  const enPx = estilos.match(/(?:font-size|line-height)\s*:\s*[^;]*\d+px|\bfont\s*:[^;]*\d+px|text-size:\s*\d+px/g) ?? [];
  if (enPx.length > 0) fallos.push(`Texto en px en ${relative(RAIZ, ruta)}: ${enPx.join(', ')}`);
  // Los puntos de corte, con los mixins de estilos/_puntos-de-corte.scss (UXD-15)
  const anchos = estilos.match(/@media[^{]*(?:min|max)-width[^{]*/g) ?? [];
  if (anchos.length > 0) fallos.push(`Punto de corte escrito a mano en ${relative(RAIZ, ruta)}: ${anchos.join(', ')}`);
}

// 5. Material, tamaños y espacios: solo tokens (UX-08). Los tokens y el tema de Material, que los definen, quedan fuera.
// Excepciones: el ajuste óptico de 1 px y los tamaños relativos en em (la huella en monoespaciada).
const sinVariables = (valor) => valor.replace(/var\([^()]*(?:\([^()]*\))?[^()]*\)/g, '');
for (const ruta of [...archivos(APP), ...archivos(ESTILOS)]) {
  if (ruta.includes(`${join('estilos', 'tokens')}`) || ruta.endsWith('_tema.scss') || ruta.endsWith('_puntos-de-corte.scss')) continue;
  const estilos = estilosDe(ruta);
  const donde = relative(RAIZ, ruta);
  const material = estilos.match(/--mat-sys-[a-z-]+/g) ?? [];
  if (material.length > 0) fallos.push(`Token de Material en ${donde}: ${material.join(', ')}`);
  for (const [, propiedad, valor] of estilos.matchAll(/(?:^|[\s{;])(font-size|line-height|font)\s*:\s*([^;{}]*);/g)) {
    if (/\d(?:rem|px)\b/.test(sinVariables(valor))) fallos.push(`Tamaño de letra suelto en ${donde}: ${propiedad}: ${valor.trim()}`);
  }
  for (const [, propiedad, valor] of estilos.matchAll(/(?:^|[\s{;])(font-weight|letter-spacing)\s*:\s*([^;{}]*);/g)) {
    if (!/^(?:var\(--conc-(?:peso|espaciado)-[a-z]+\)|inherit)$/.test(valor.trim())) fallos.push(`${propiedad === 'font-weight' ? 'Peso' : 'Espaciado entre letras'} a mano en ${donde}: ${valor.trim()}`);
  }
  for (const [, propiedad, valor] of estilos.matchAll(/(?:^|[\s{;])((?:margin|padding|gap|row-gap|column-gap)(?:-[a-z]+)*)\s*:\s*([^;{}]*);/g)) {
    const sueltos = (sinVariables(valor).match(/-?\d*\.?\d+(?:px|rem|em)\b/g) ?? []).filter((v) => !/^-?(?:0(?:px|rem)?|1px)$/.test(v));
    if (sueltos.length > 0) fallos.push(`Espacio suelto en ${donde}: ${propiedad}: ${valor.trim()}`);
  }
}

// 2. Contraste de los tokens
const tokens = new Map(
  Array.from(readFileSync(join(ESTILOS, 'tokens/_color.scss'), 'utf8').matchAll(/(--conc-[a-z-]+):\s*(#[0-9a-f]{6})\b/g), (m) => [
    m[1],
    m[2],
  ]),
);
const luminancia = (hex) => {
  const canal = (i) => {
    const c = parseInt(hex.slice(1 + i * 2, 3 + i * 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * canal(0) + 0.7152 * canal(1) + 0.0722 * canal(2);
};
const contraste = (a, b) => {
  const [claro, oscuro] = [luminancia(a), luminancia(b)].sort((x, y) => y - x);
  return (claro + 0.05) / (oscuro + 0.05);
};
const pares = [
  // [delante, detrás, mínimo]
  ['--conc-texto', '--conc-superficie', 4.5],
  ['--conc-texto', '--conc-fondo', 4.5],
  ['--conc-texto-secundario', '--conc-superficie', 4.5],
  ['--conc-texto-secundario', '--conc-fondo', 4.5],
  ['--conc-texto-secundario', '--conc-cabecera-tabla', 4.5],
  ['--conc-texto-secundario', '--conc-fila-hover', 4.5],
  ['--conc-texto-secundario', '--conc-marca-suave', 4.5],
  ['--conc-marca', '--conc-superficie', 4.5],
  ['--conc-marca-intenso', '--conc-marca-suave', 4.5],
  ['--conc-marca-intenso', '--conc-marca-tenue', 4.5],
  ['--conc-marca-intenso', '--conc-llave', 4.5],
  // Enlaces y botones de texto, en el azul intenso, sobre todos los fondos donde van (UXQ-01, AP-431)
  ['--conc-marca-intenso', '--conc-superficie', 4.5],
  ['--conc-marca-intenso', '--conc-fondo', 4.5],
  ['--conc-marca-intenso', '--conc-esqueleto', 4.5],
  ['--conc-marca-intenso', '--conc-peligro-contenedor', 4.5],
  ['--conc-marca-intenso', '--conc-advertencia-contenedor', 4.5],
  ['--conc-marca-intenso', '--conc-exito-contenedor', 4.5],
  ['--conc-marca-intenso', '--conc-informacion-contenedor', 4.5],
  ['--conc-marca-intenso', '--conc-neutro-contenedor', 4.5],
  ['--conc-sobre-marca', '--conc-marca', 4.5],
  ['--conc-sobre-marca', '--conc-marca-intenso', 4.5],
  ['--conc-exito', '--conc-exito-contenedor', 4.5],
  ['--conc-advertencia', '--conc-advertencia-contenedor', 4.5],
  ['--conc-peligro', '--conc-peligro-contenedor', 4.5],
  ['--conc-peligro', '--conc-peligro-suave', 4.5],
  ['--conc-informacion', '--conc-informacion-contenedor', 4.5],
  ['--conc-neutro', '--conc-neutro-contenedor', 4.5],
  // El borde de los botones secundarios y de los campos, sobre los fondos donde van (N04; 1.4.11)
  ['--conc-borde-control', '--conc-superficie', 3],
  ['--conc-borde-control', '--conc-fondo', 3],
  ['--conc-barra-peligro', '--conc-superficie', 3],
  ['--conc-barra-advertencia', '--conc-superficie', 3],
  ['--conc-barra-exito', '--conc-superficie', 3],
  ['--conc-barra-informacion', '--conc-superficie', 3],
  ['--conc-barra-neutro', '--conc-superficie', 3],
  // El anillo de foco sobre el fondo gris (1.4.11)
  ['--conc-marca', '--conc-fondo', 3],
  // El borde de la fila elegida (--conc-borde-fila-elegida = --conc-marca) sobre sus dos fondos (UXM-02; 1.4.11)
  ['--conc-marca', '--conc-marca-suave', 3],
  ['--conc-marca', '--conc-marca-tenue', 3],
  // El marcador del elemento activo del menú, sobre su fondo blanco (UXM-12; 1.4.11)
  ['--conc-marca', '--conc-sobre-marca', 3],
];
for (const [delante, detras, minimo] of pares) {
  const [a, b] = [tokens.get(delante), tokens.get(detras)];
  if (!a || !b) {
    fallos.push(`Falta el token ${a ? detras : delante}`);
    continue;
  }
  const valor = contraste(a, b);
  if (valor < minimo) fallos.push(`Contraste ${delante} sobre ${detras}: ${valor.toFixed(2)} < ${minimo}`);
}

// 3. El tema usa los mismos colores
const tema = readFileSync(join(ESTILOS, '_tema.scss'), 'utf8');
const delTema = (clave) => tema.match(new RegExp(`[\\s(]${clave}: (#[0-9a-f]{6})`))?.[1];
for (const [clave, token] of [
  ['primary', '--conc-marca'],
  ['on-primary', '--conc-sobre-marca'],
  ['on-surface', '--conc-texto'],
  ['on-surface-variant', '--conc-texto-secundario'],
  ['surface', '--conc-superficie'],
  ['background', '--conc-fondo'],
  ['surface-container-high', '--conc-esqueleto'],
  ['outlined-outline-color', '--conc-borde-control'],
  ['container-color', '--conc-marca-oscuro'],
  ['text-label-text-color', '--conc-marca-intenso'],
  ['outlined-focus-label-text-color', '--conc-marca-intenso'],
  ['filled-container-color', '--conc-peligro'],
  // El error de los campos, en Peligro (UXM-03)
  ['error', '--conc-peligro'],
]) {
  if (delTema(clave) !== tokens.get(token)) fallos.push(`El tema (${clave}: ${delTema(clave)}) no coincide con ${token} (${tokens.get(token)})`);
}

if (fallos.length > 0) {
  console.error(`Sistema de diseño: ${fallos.length} fallos\n- ${fallos.join('\n- ')}`);
  process.exit(1);
}
console.log(`Sistema de diseño: sin colores sueltos ni de Material, sin tamaños, pesos, espacios, textos en px ni puntos de corte a mano; ${pares.length} pares de contraste y el tema, en orden.`);
