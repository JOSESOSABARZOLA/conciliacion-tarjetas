package com.veris.conciliacion.api.web.sobrantes;

import java.util.List;

/** Los sobrantes derivados, con el estado en que quedan (OPA-036; AP-225). */
public record SobranteDerivarResponse(List<Derivado> derivados) {

    public record Derivado(long sobranteId, String estado) {}
}
