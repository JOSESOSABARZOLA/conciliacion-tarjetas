package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;

/**
 * Una cuenta por cobrar de la carga sellada en la corrida que todavía puede cruzarse (DEC-006).
 *
 * @param id su fila ({@code partidas_abiertas_erp.id})
 * @param identidadHash su identidad de negocio: un solo cruce vivo por identidad (DEC-006 p. 2)
 * @param llave sus llaves de cruce
 * @param valor su importe
 */
public record PartidaCandidata(long id, String identidadHash, LlaveDeCruce llave, Money valor) {}
