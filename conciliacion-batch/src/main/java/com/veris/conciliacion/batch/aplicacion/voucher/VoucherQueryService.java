package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.VoucherFila;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.Recuento;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los vouchers para la corrida. Solo lee. */
@Service
public class VoucherQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> TEXTOS = new TypeReference<>() {};

    private final VoucherRepository vouchers;

    public VoucherQueryService(VoucherRepository vouchers) {
        this.vouchers = vouchers;
    }

    /**
     * Un voucher de una corrida.
     *
     * @param llaves sus llaves de cruce por campo canónico, ya normalizadas
     * @param raw su registro original, por nombre de columna
     */
    public record VoucherDeCorrida(
            long id,
            long archivoId,
            Long liquidacionId,
            long corteId,
            Map<String, String> llaves,
            Money valor,
            boolean esRechazo,
            String estado,
            Map<String, String> raw) {}

    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> deLosArchivos(List<Long> archivos) {
        return vouchers.deLosArchivos(archivos).stream()
                .map(VoucherQueryService::deCorrida)
                .toList();
    }

    /** Los vouchers conciliados de un corte que todavía no se exportaron (RB-32). */
    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> conciliadosDelCorte(long corteId) {
        return vouchers.deCorteYEstado(corteId, "CONCILIADA").stream()
                .map(VoucherQueryService::deCorrida)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> porIds(List<Long> ids) {
        return vouchers.porIds(ids).stream().map(VoucherQueryService::deCorrida).toList();
    }

    /** Cuántos vouchers de unos archivos hay en cada estado y cuánto suman. */
    @Transactional(readOnly = true)
    public Map<String, Recuento> recuentoPorEstado(List<Long> archivos) {
        Map<String, Recuento> recuentos = new LinkedHashMap<>();
        vouchers.recuentoPorEstado(archivos)
                .forEach(fila ->
                        recuentos.put(fila.estado(), new Recuento(fila.vouchers(), Money.exacto(fila.valor()))));
        return recuentos;
    }

    private static VoucherDeCorrida deCorrida(VoucherFila fila) {
        return new VoucherDeCorrida(
                fila.id(),
                fila.archivoId(),
                fila.liquidacionId(),
                fila.corteId(),
                fila.llaves(),
                Money.exacto(fila.valorBruto()),
                fila.esRechazo(),
                fila.estado(),
                JSON.readValue(fila.raw(), TEXTOS));
    }
}
