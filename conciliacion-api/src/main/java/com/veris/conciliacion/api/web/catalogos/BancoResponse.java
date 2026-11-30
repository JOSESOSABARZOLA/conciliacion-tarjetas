package com.veris.conciliacion.api.web.catalogos;

import java.util.List;

/** Un banco del catálogo (OPA-003). */
public record BancoResponse(
        long id, String codigo, String nombre, boolean esAdquirente, boolean esReceptor, List<String> marcas) {}
