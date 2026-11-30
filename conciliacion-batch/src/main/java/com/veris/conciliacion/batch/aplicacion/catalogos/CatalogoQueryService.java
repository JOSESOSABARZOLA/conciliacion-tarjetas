package com.veris.conciliacion.batch.aplicacion.catalogos;

import com.veris.conciliacion.batch.persistencia.catalogos.Banco;
import com.veris.conciliacion.batch.persistencia.catalogos.BancoRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los catálogos (CMP-CFG). Solo lee. */
@Service
public class CatalogoQueryService {

    private final BancoRepository bancos;

    public CatalogoQueryService(BancoRepository bancos) {
        this.bancos = bancos;
    }

    /** El identificador del banco con ese código, el mismo que el de su pack. */
    @Transactional(readOnly = true)
    public Optional<Long> idDeBanco(String codigo) {
        return bancos.findByCodigo(codigo).map(Banco::getId);
    }

    /** El código del banco con ese identificador: el nombre de la carpeta de su pack. */
    @Transactional(readOnly = true)
    public Optional<String> codigoDeBanco(long id) {
        return bancos.findById(id).map(Banco::getCodigo);
    }
}
