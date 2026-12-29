package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService.BancoDelCatalogo;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.VerificacionDeSobrante.Verificacion;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionQueryService;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository.SobranteFila;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los sobrantes: activos e histórico (OPA-035; SCR-010). Solo lee. */
@Service
public class SobranteQueryService {

    /** Los filtros de la lista. */
    public record FiltrosDeSobrantes(
            Optional<Long> bancoId,
            Optional<Long> corteId,
            Optional<String> estado,
            Optional<String> texto,
            Optional<LocalDate> desde,
            Optional<LocalDate> hasta) {}

    /** Los órdenes que admite la lista (SCR-010: fecha descendente al abrir). */
    public enum OrdenDeSobrantes {
        FECHA_DESC,
        FECHA_ASC,
        VALOR_DESC,
        VALOR_ASC
    }

    /**
     * Un sobrante de la lista.
     *
     * @param verificacion las comprobaciones de VF-28 sobre su vale, como están hoy
     * @param documentoErp el número del documento del ERP en que se registró, si ya se contabilizó
     * @param corteId el de su error de origen, si nació de uno (AP-536)
     * @param estadoCorte el de ese corte: en uno cerrado, el sobrante no vuelve a errores
     */
    public record SobranteListado(
            long id,
            long transaccionId,
            LocalDate fecha,
            Money valor,
            String bancoLiquidador,
            String textoTransaccion,
            Verificacion verificacion,
            String estado,
            Optional<String> documentoErp,
            Optional<Long> corteId,
            Optional<String> estadoCorte) {}

    public record PaginaDeSobrantes(
            List<SobranteListado> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    private final SobranteRepository sobrantes;
    private final ErrorConciliacionRepository errores;
    private final VerificacionDeSobrante verificacion;
    private final CatalogoQueryService catalogos;
    private final ExportacionQueryService exportaciones;
    private final CorteQueryService cortes;

    public SobranteQueryService(
            SobranteRepository sobrantes,
            ErrorConciliacionRepository errores,
            VerificacionDeSobrante verificacion,
            CatalogoQueryService catalogos,
            ExportacionQueryService exportaciones,
            CorteQueryService cortes) {
        this.sobrantes = sobrantes;
        this.errores = errores;
        this.verificacion = verificacion;
        this.catalogos = catalogos;
        this.exportaciones = exportaciones;
        this.cortes = cortes;
    }

    @Transactional(readOnly = true)
    public PaginaDeSobrantes lista(FiltrosDeSobrantes filtros, OrdenDeSobrantes orden, int pagina, int tamano) {
        SobranteRepository.Filtros sql = new SobranteRepository.Filtros(
                filtros.bancoId().orElse(null),
                filtros.corteId().orElse(null),
                filtros.estado().orElse(null),
                filtros.texto().orElse(null),
                filtros.desde().orElse(null),
                filtros.hasta().orElse(null));
        long total = sobrantes.contar(sql);
        List<SobranteFila> filas =
                sobrantes.pagina(sql, SobranteRepository.Orden.valueOf(orden.name()), (long) pagina * tamano, tamano);
        return new PaginaDeSobrantes(listados(filas), pagina, tamano, total, (int) ((total + tamano - 1) / tamano));
    }

    /**
     * Los sobrantes del corte que siguen registrados, sin exportar, contados ahora (AP-327): no los de la última corrida.
     */
    @Transactional(readOnly = true)
    public long sinExportarDelCorte(long corteId) {
        return sobrantes.contar(new SobranteRepository.Filtros(null, corteId, "REGISTRADO", null, null, null));
    }

    @Transactional(readOnly = true)
    public Optional<SobranteListado> porId(long id) {
        return sobrantes.porId(id).map(fila -> listados(List.of(fila)).getFirst());
    }

    /** La verificación, los liquidadores, los documentos y los cortes se piden una vez por página. */
    private List<SobranteListado> listados(List<SobranteFila> filas) {
        Map<Long, String> candidatosDelError = errores.candidatos(filas.stream()
                .map(SobranteFila::errorId)
                .filter(Objects::nonNull)
                .toList());
        Map<Long, String> candidatosDelVale = new HashMap<>();
        filas.forEach(fila -> candidatosDelVale.put(
                fila.transaccionId(),
                Optional.ofNullable(fila.errorId()).map(candidatosDelError::get).orElse(null)));
        Map<Long, Verificacion> verificadas = verificacion.verificar(candidatosDelVale);
        Map<Long, String> liquidadores =
                catalogos.bancos().stream().collect(Collectors.toMap(BancoDelCatalogo::id, BancoDelCatalogo::nombre));
        Map<Long, String> documentos = exportaciones.documentosDeSobrantes(
                filas.stream().map(SobranteFila::id).toList());
        Map<Long, String> estadosDeCorte = cortes.estados(filas.stream()
                .map(SobranteFila::corteId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return filas.stream()
                .map(fila -> new SobranteListado(
                        fila.id(),
                        fila.transaccionId(),
                        fila.fecha(),
                        Money.exacto(fila.valor()),
                        liquidadores.getOrDefault(fila.bancoLiquidadorId(), "Banco " + fila.bancoLiquidadorId()),
                        fila.textoTransaccion(),
                        verificadas.get(fila.transaccionId()),
                        fila.estado(),
                        Optional.ofNullable(documentos.get(fila.id())),
                        Optional.ofNullable(fila.corteId()),
                        Optional.ofNullable(fila.corteId()).map(estadosDeCorte::get)))
                .toList();
    }
}
