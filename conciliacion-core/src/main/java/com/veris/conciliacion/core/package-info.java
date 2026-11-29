/**
 * Núcleo de dominio de la conciliación de tarjetas.
 *
 * <p>Java puro: no depende de Spring, de JPA ni de JDBC, ni de ningún otro módulo, y ningún
 * paquete ni clase lleva el nombre de un banco (DEC-008, reglas R-01 a R-03). Expone sus puertos
 * hacia fuera; los implementa {@code conciliacion-batch}.
 */
package com.veris.conciliacion.core;
