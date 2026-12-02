package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository;
import java.util.Collection;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de las exportaciones al ERP. Solo lee. */
@Service
public class ExportacionQueryService {

    private final ExportacionRepository exportaciones;

    public ExportacionQueryService(ExportacionRepository exportaciones) {
        this.exportaciones = exportaciones;
    }

    /** El documento del ERP de cada vale ya contabilizado; los demás no aparecen (SCR-006, SCR-013). */
    @Transactional(readOnly = true)
    public Map<Long, String> documentosDelErp(Collection<Long> transacciones) {
        return exportaciones.documentosDe(transacciones);
    }

    /** El documento del ERP de cada sobrante ya contabilizado; los demás no aparecen (SCR-010). */
    @Transactional(readOnly = true)
    public Map<Long, String> documentosDeSobrantes(Collection<Long> sobrantes) {
        return exportaciones.documentosDeSobrantes(sobrantes);
    }
}
