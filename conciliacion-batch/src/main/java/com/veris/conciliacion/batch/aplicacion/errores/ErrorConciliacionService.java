package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.ErrorNuevo;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** El dueño de {@code errores_conciliacion} (CMP-EXC). */
@Service
public class ErrorConciliacionService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ErrorConciliacionRepository errores;

    public ErrorConciliacionService(ErrorConciliacionRepository errores) {
        this.errores = errores;
    }

    /**
     * Un error de la corrida, con dónde está su vale.
     *
     * @param liquidacionId la liquidación del vale
     * @param corteId el corte del vale
     */
    public record ErrorDeCorrida(ErrorDelVoucher error, Long liquidacionId, long corteId) {}

    /**
     * Lo no cruzado de un bloque de la corrida, abierto y con su motivo (HU-036), en su transacción (TRX-04). Las
     * candidatas se guardan por su fila y su identidad, sin sus datos.
     */
    @Transactional
    public void registrar(long corridaId, List<ErrorDeCorrida> bloque) {
        errores.insertar(bloque.stream()
                .map(deCorrida -> new ErrorNuevo(
                        deCorrida.error().voucherId(),
                        corridaId,
                        deCorrida.liquidacionId(),
                        deCorrida.corteId(),
                        deCorrida.error().motivo().name(),
                        deCorrida.error().detalle(),
                        candidatos(deCorrida.error())))
                .toList());
    }

    private static String candidatos(ErrorDelVoucher error) {
        if (error.candidatos().isEmpty()) {
            return null;
        }
        ArrayNode candidatos = JSON.createArrayNode();
        error.candidatos()
                .forEach(partida -> candidatos
                        .addObject()
                        .put("partida_erp_id", partida.id())
                        .put("identidad_hash", partida.identidadHash()));
        return candidatos.toString();
    }
}
