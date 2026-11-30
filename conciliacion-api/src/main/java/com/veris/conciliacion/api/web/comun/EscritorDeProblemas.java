package com.veris.conciliacion.api.web.comun;

import com.veris.conciliacion.core.puertos.Reloj;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Construye y escribe los errores de la API, también desde los filtros de seguridad, que no pasan por los controladores. */
@Component
public class EscritorDeProblemas {

    private final JsonMapper json;
    private final Reloj reloj;

    public EscritorDeProblemas(JsonMapper json, Reloj reloj) {
        this.json = json;
        this.reloj = reloj;
    }

    public Problema problema(
            int status, String codigo, String quePaso, String porQue, List<Problema.Detalle> detalles) {
        return new Problema(
                status,
                codigo,
                quePaso,
                porQue,
                null,
                detalles.isEmpty() ? null : List.copyOf(detalles),
                MDC.get(FiltroIdDePeticion.CLAVE_MDC),
                reloj.ahora());
    }

    public void escribir(HttpServletResponse respuesta, int status, String codigo, String quePaso) throws IOException {
        respuesta.setStatus(status);
        respuesta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        respuesta.setCharacterEncoding("UTF-8");
        json.writeValue(respuesta.getOutputStream(), problema(status, codigo, quePaso, null, List.of()));
    }
}
