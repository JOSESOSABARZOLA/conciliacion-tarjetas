package com.veris.conciliacion.batch.persistencia.parametros;

import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** {@code bank_packs}: solo insertar y buscar. Lo usan solo los servicios de parámetros (R-06). */
public interface BankPackRepository extends Repository<BankPackFila, Long> {

    BankPackFila save(BankPackFila fila);

    Optional<BankPackFila> findByPackHash(String packHash);

    /** El pack de un banco con esa versión ({@code ux_bp_version}). */
    boolean existsByBancoIdAndPackVersion(Long bancoId, String packVersion);

    /** El pack común con esa versión: sin banco ({@code ux_bp_version}, que trata los nulos como iguales). */
    boolean existsByBancoIdIsNullAndPackVersion(String packVersion);

    Optional<BankPackFila> findById(Long id);

    /** Todas las versiones, de la más reciente a la más antigua (SCR-018). */
    List<BankPackFila> findAllByOrderByDesplegadoAtDescIdDesc();

    /** Las versiones de un banco, de la más reciente a la más antigua (SCR-018). */
    List<BankPackFila> findByBancoIdOrderByDesplegadoAtDescIdDesc(Long bancoId);
}
