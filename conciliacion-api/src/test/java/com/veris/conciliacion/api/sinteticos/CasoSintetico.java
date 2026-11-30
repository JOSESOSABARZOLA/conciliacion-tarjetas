package com.veris.conciliacion.api.sinteticos;

/**
 * Los casos que cubre la entrega sintética de Diners (TSK-040; TEST_CASE_STRATEGY §5). El resultado esperado es
 * provisional: lo confirma la corrida (pieza 6), con el cruce exacto por lote, voucher y autorización (AP-186).
 */
enum CasoSintetico {
    EXACTO("Vale con su partida en BC: mismas llaves y mismo valor", "Conciliado"),
    EXACTO_DIFERIDO("Vale diferido a 3 cuotas (plan 3), con su partida en BC", "Conciliado"),
    CEROS_A_LA_IZQUIERDA(
            "La partida de BC trae el lote y el voucher con ceros a la izquierda; en Diners llegan como número",
            "Conciliado: los ceros se quitan a los dos lados (AP-188)"),
    DIF_VALOR_CENTAVOS("La partida de BC vale 0.01 más que el vale", "Error DIF_VALOR_CENTAVOS"),
    SIN_REGISTRO("El vale no tiene partida en BC", "Error SIN_REGISTRO"),
    RECHAZO_BANCO(
            "Diners rechazó el vale (estado 2 y causal 1, sintéticos); la partida está en BC", "Error RECHAZO_BANCO"),
    COLISION("Dos partidas de BC con las mismas llaves y el mismo valor", "Error COLISION"),
    OTRO_BANCO(
            "La partida de BC está registrada con el perfil y la cuenta de otro banco",
            "Conciliado: el cruce busca en todos los bancos (RB-17; AP-191, decisión 3)"),
    PERFIL_EXCLUIDO("Partida de BC con el perfil «clientes generales», sin vale", "Excluida del cruce (RB-12)"),
    PARTIDA_SIN_VALE("Partida de BC de Diners sin vale en esta entrega", "Sigue abierta en BC");

    private final String descripcion;
    private final String esperado;

    CasoSintetico(String descripcion, String esperado) {
        this.descripcion = descripcion;
        this.esperado = esperado;
    }

    String descripcion() {
        return descripcion;
    }

    String esperado() {
        return esperado;
    }
}
