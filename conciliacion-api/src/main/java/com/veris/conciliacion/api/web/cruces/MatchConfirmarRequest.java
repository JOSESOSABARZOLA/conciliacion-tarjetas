package com.veris.conciliacion.api.web.cruces;

/**
 * Confirmar un cruce propuesto (OPA-032).
 *
 * @param partidaElegidaId otra de sus candidatas, para cruzar el vale con ella; sin ella se confirma la propuesta
 */
public record MatchConfirmarRequest(Long partidaElegidaId) {}
