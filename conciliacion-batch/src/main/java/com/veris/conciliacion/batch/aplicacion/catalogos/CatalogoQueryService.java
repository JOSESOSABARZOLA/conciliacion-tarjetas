package com.veris.conciliacion.batch.aplicacion.catalogos;

import com.veris.conciliacion.batch.persistencia.catalogos.Banco;
import com.veris.conciliacion.batch.persistencia.catalogos.BancoRepository;
import com.veris.conciliacion.batch.persistencia.catalogos.CatalogoRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los catálogos (CMP-CFG). Solo lee. */
@Service
public class CatalogoQueryService {

    private final BancoRepository bancos;
    private final CatalogoRepository catalogo;

    public CatalogoQueryService(BancoRepository bancos, CatalogoRepository catalogo) {
        this.bancos = bancos;
        this.catalogo = catalogo;
    }

    /** Un banco del catálogo, con sus marcas. */
    public record BancoDelCatalogo(
            long id, String codigo, String nombre, boolean esAdquirente, boolean esReceptor, List<String> marcas) {}

    /** Los bancos activos, por nombre. */
    @Transactional(readOnly = true)
    public List<BancoDelCatalogo> bancos() {
        return catalogo.bancosActivos().stream()
                .map(banco -> new BancoDelCatalogo(
                        banco.id(),
                        banco.codigo(),
                        banco.nombre(),
                        banco.esAdquirente(),
                        banco.esReceptor(),
                        banco.marcas()))
                .toList();
    }

    /** El nombre de cada motivo de error, por su código. */
    @Transactional(readOnly = true)
    public Map<String, String> etiquetasDeMotivos() {
        Map<String, String> etiquetas = new LinkedHashMap<>();
        catalogo.motivosDeError().forEach(motivo -> etiquetas.put(motivo.codigo(), motivo.nombre()));
        return etiquetas;
    }

    /** El identificador del banco con ese código, el mismo que el de su pack. */
    @Transactional(readOnly = true)
    public Optional<Long> idDeBanco(String codigo) {
        return bancos.findByCodigo(codigo).map(Banco::getId);
    }

    /** El nombre del banco con ese identificador, el que muestra el panel. */
    @Transactional(readOnly = true)
    public Optional<String> nombreDeBanco(long id) {
        return bancos.findById(id).map(Banco::getNombre);
    }

    /** El código del banco con ese identificador: el nombre de la carpeta de su pack. */
    @Transactional(readOnly = true)
    public Optional<String> codigoDeBanco(long id) {
        return bancos.findById(id).map(Banco::getCodigo);
    }

    /** La cuenta principal y activa de un banco receptor, donde se carga su estado de cuenta (AP-226). */
    @Transactional(readOnly = true)
    public Optional<Long> cuentaPrincipal(long bancoId) {
        return catalogo.cuentaPrincipal(bancoId);
    }
}
