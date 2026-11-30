package com.veris.conciliacion.batch.persistencia.catalogos;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/** Lectura del catálogo de bancos. Solo lo usa el servicio de catálogos (R-06). */
public interface BancoRepository extends Repository<Banco, Long> {

    Optional<Banco> findByCodigo(String codigo);

    Optional<Banco> findById(Long id);
}
