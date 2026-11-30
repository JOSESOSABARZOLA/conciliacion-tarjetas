package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.ErrorFila;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.Pendiente;
import com.veris.conciliacion.core.canonical.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los errores de conciliación (CMP-EXC). Solo lee. */
@Service
public class ErrorConciliacionQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Cuántos ids van en cada consulta: el controlador de PostgreSQL admite 32.767 parámetros por sentencia. */
    private static final int IDS_POR_CONSULTA = 1_000;

    private final ErrorConciliacionRepository errores;
    private final VoucherQueryService vouchers;
    private final IngestaQueryService ingesta;
    private final CatalogoQueryService catalogos;

    public ErrorConciliacionQueryService(
            ErrorConciliacionRepository errores,
            VoucherQueryService vouchers,
            IngestaQueryService ingesta,
            CatalogoQueryService catalogos) {
        this.errores = errores;
        this.vouchers = vouchers;
        this.ingesta = ingesta;
        this.catalogos = catalogos;
    }

    @Transactional(readOnly = true)
    public long abiertosDelCorte(long corteId) {
        return errores.abiertosDelCorte(corteId);
    }

    /** Los errores pendientes de un motivo: cuántos y por cuánto, según el valor de sus vales. */
    public record PorMotivo(String motivo, String etiqueta, long cantidad, Money monto) {}

    /** Los errores de un corte, pendientes por motivo (CA-036-02). */
    public record ResumenDeErrores(long pendientes, long resueltos, List<PorMotivo> porMotivo) {}

    @Transactional(readOnly = true)
    public ResumenDeErrores resumen(long corteId) {
        ErrorConciliacionRepository.Recuentos recuentos = errores.recuentos(corteId);
        List<Pendiente> pendientes = errores.pendientes(corteId);
        Map<Long, Money> valores = valoresDeLosVales(
                pendientes.stream().map(Pendiente::transaccionId).distinct().toList());
        Map<String, Long> cantidades = new LinkedHashMap<>();
        Map<String, Money> montos = new HashMap<>();
        for (Pendiente pendiente : pendientes) {
            cantidades.merge(pendiente.motivo(), 1L, Long::sum);
            montos.merge(pendiente.motivo(), valores.getOrDefault(pendiente.transaccionId(), Money.CERO), Money::mas);
        }
        Map<String, String> etiquetas = catalogos.etiquetasDeMotivos();
        List<PorMotivo> porMotivo = new ArrayList<>();
        cantidades.forEach((motivo, cantidad) -> porMotivo.add(
                new PorMotivo(motivo, etiquetas.getOrDefault(motivo, motivo), cantidad, montos.get(motivo))));
        return new ResumenDeErrores(recuentos.pendientes(), recuentos.resueltos(), porMotivo);
    }

    /**
     * Un error de la bandeja. El valor en el ERP y la diferencia solo se conocen cuando el error tiene una única cuenta
     * por cobrar candidata, como la diferencia de valor.
     */
    public record ErrorDeLaBandeja(
            long id,
            long transaccionId,
            String voucher,
            String lote,
            String autorizacion,
            Money valorBanco,
            Money valorErp,
            Money diferencia,
            String motivo,
            String etiqueta,
            String detalle,
            String estado) {}

    /** Una página de la bandeja, al estilo de Spring Data. */
    public record PaginaDeErrores(
            List<ErrorDeLaBandeja> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    /** Los errores de un corte, opcionalmente de un motivo y un estado, por páginas y en orden de id. */
    @Transactional(readOnly = true)
    public PaginaDeErrores bandeja(long corteId, String motivo, String estado, int pagina, int tamano) {
        long total = errores.contar(corteId, motivo, estado);
        List<ErrorFila> filas = errores.pagina(corteId, motivo, estado, pagina * tamano, tamano);
        Map<Long, VoucherDeCorrida> delVoucher = new HashMap<>();
        vouchers.porIds(filas.stream().map(ErrorFila::transaccionId).toList())
                .forEach(voucher -> delVoucher.put(voucher.id(), voucher));
        Map<Long, Long> candidataUnica = new HashMap<>();
        filas.forEach(
                fila -> candidataUnica(fila.candidatos()).ifPresent(partida -> candidataUnica.put(fila.id(), partida)));
        Map<Long, Money> valoresErp = ingesta.valoresDePartidas(List.copyOf(candidataUnica.values()));
        Map<String, String> etiquetas = catalogos.etiquetasDeMotivos();
        List<ErrorDeLaBandeja> contenido = new ArrayList<>();
        for (ErrorFila fila : filas) {
            VoucherDeCorrida voucher = delVoucher.get(fila.transaccionId());
            Money valorBanco = voucher == null ? null : voucher.valor();
            Money valorErp =
                    candidataUnica.containsKey(fila.id()) ? valoresErp.get(candidataUnica.get(fila.id())) : null;
            contenido.add(new ErrorDeLaBandeja(
                    fila.id(),
                    fila.transaccionId(),
                    voucher == null ? null : voucher.llaves().get("voucher"),
                    voucher == null ? null : voucher.llaves().get("lote"),
                    voucher == null ? null : voucher.llaves().get("autorizacion"),
                    valorBanco,
                    valorErp,
                    valorBanco == null || valorErp == null ? null : valorBanco.menos(valorErp),
                    fila.motivo(),
                    etiquetas.getOrDefault(fila.motivo(), fila.motivo()),
                    fila.detalle(),
                    fila.estado()));
        }
        int totalPaginas = tamano == 0 ? 0 : (int) ((total + tamano - 1) / tamano);
        return new PaginaDeErrores(contenido, pagina, tamano, total, totalPaginas);
    }

    private static Optional<Long> candidataUnica(String candidatos) {
        if (candidatos == null) {
            return Optional.empty();
        }
        JsonNode lista = JSON.readTree(candidatos);
        return lista.size() == 1
                ? Optional.of(lista.get(0).path("partida_erp_id").asLong())
                : Optional.empty();
    }

    private Map<Long, Money> valoresDeLosVales(List<Long> ids) {
        Map<Long, Money> valores = new HashMap<>();
        enTrozos(ids, trozo -> vouchers.porIds(trozo).forEach(voucher -> valores.put(voucher.id(), voucher.valor())));
        return valores;
    }

    private static <T> void enTrozos(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += IDS_POR_CONSULTA) {
            accion.accept(elementos.subList(desde, Math.min(desde + IDS_POR_CONSULTA, elementos.size())));
        }
    }
}
