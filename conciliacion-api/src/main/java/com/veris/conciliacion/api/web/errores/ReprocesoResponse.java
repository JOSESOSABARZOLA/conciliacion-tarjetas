package com.veris.conciliacion.api.web.errores;

/** El reproceso lanzado (OPA-029): su corrida y cuántos errores vuelve a cruzar. */
public record ReprocesoResponse(long corridaId, String tipo, int alcance) {}
