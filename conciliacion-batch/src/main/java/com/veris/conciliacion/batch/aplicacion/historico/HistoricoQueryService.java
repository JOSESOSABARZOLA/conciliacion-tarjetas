package com.veris.conciliacion.batch.aplicacion.historico;

import com.veris.conciliacion.batch.persistencia.historico.HistoricoRepository;
import com.veris.conciliacion.batch.persistencia.historico.HistoricoRepository.ElementoFila;
import com.veris.conciliacion.batch.persistencia.historico.HistoricoRepository.Filtros;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El histórico (SCR-016; HU-053; AP-231): cualquier corrida, archivo, descarga automática, exportación o exportable
 * pasado. Solo lee. La depuración por retención aún no existe (Q-59): nada aparece depurado.
 */
@Service
public class HistoricoQueryService {

    /** Los tipos de elemento, con los nombres del contrato. */
    public static final List<String> TIPOS = List.of("CORRIDA", "ARCHIVO", "DESCARGA_RPA", "EXPORTACION", "EXPORTABLE");

    /** Cuántas filas lleva como máximo el Excel del histórico. */
    public static final int FILAS_DEL_EXCEL = 100_000;

    /** Un elemento del histórico, con la fecha del evento en Ecuador. */
    public record Elemento(
            String tipo,
            long id,
            Optional<Long> bancoId,
            Optional<Long> corteId,
            Optional<LocalDate> fecha,
            String estado,
            String resumen) {}

    /** Los filtros de la búsqueda; uno nulo no filtra. Las fechas son de Ecuador. */
    public record FiltrosDelHistorico(
            Long bancoId, LocalDate desde, LocalDate hasta, String tipo, String estado, String texto) {

        Filtros paraLaVista() {
            return new Filtros(bancoId, desde, hasta, tipo, estado, texto);
        }
    }

    public record PaginaDelHistorico(
            List<Elemento> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    private final HistoricoRepository historico;

    public HistoricoQueryService(HistoricoRepository historico) {
        this.historico = historico;
    }

    @Transactional(readOnly = true)
    public PaginaDelHistorico buscar(FiltrosDelHistorico filtros, boolean ascendente, int pagina, int tamano) {
        long total = historico.contar(filtros.paraLaVista());
        List<Elemento> contenido =
                historico.pagina(filtros.paraLaVista(), ascendente, (long) pagina * tamano, tamano).stream()
                        .map(HistoricoQueryService::elemento)
                        .toList();
        return new PaginaDelHistorico(contenido, pagina, tamano, total, (int) ((total + tamano - 1) / tamano));
    }

    /** Lo mismo que la búsqueda, sin paginar, hasta {@value #FILAS_DEL_EXCEL} filas. */
    @Transactional(readOnly = true)
    public List<Elemento> paraExcel(FiltrosDelHistorico filtros, boolean ascendente) {
        return historico.pagina(filtros.paraLaVista(), ascendente, 0, FILAS_DEL_EXCEL).stream()
                .map(HistoricoQueryService::elemento)
                .toList();
    }

    private static Elemento elemento(ElementoFila fila) {
        return new Elemento(
                fila.tipo(),
                fila.id(),
                Optional.ofNullable(fila.bancoId()),
                Optional.ofNullable(fila.corteId()),
                Optional.ofNullable(fila.ocurridoAt())
                        .map(momento ->
                                momento.atZoneSameInstant(Reloj.ZONA_NEGOCIO).toLocalDate()),
                fila.estado(),
                fila.resumen());
    }
}
