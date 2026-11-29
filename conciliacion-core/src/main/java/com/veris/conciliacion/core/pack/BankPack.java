package com.veris.conciliacion.core.pack;

/**
 * Un pack validado y compilado, inmutable (DOC-013 §3.1.6).
 *
 * <p>{@code config} es la serialización canónica de todo el pack: JSON con las claves ordenadas y sin comentarios.
 * Sobre ella se calcula la huella, y es lo que se guarda en {@code bank_packs.config}. Las vistas tipadas de cada
 * archivo (layouts, cruce, cálculos y contabilización) se añaden con las piezas que las usan.
 *
 * @param ref identidad del pack desplegado
 * @param ambito liquidador o común
 * @param modo borrador o producción
 * @param config contenido compilado, en JSON canónico
 */
public record BankPack(BankPackRef ref, AmbitoPack ambito, ModoPack modo, String config) {}
