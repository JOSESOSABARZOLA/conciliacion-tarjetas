package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.batch.persistencia.parametros.BankPackFila;
import com.veris.conciliacion.batch.persistencia.parametros.BankPackRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los packs desplegados en esta instancia, en memoria: se compilan una vez por despliegue (DOC-013 §3.1.6). Solo lee:
 * de {@code bank_packs}, solo la versión de un pack que ya no está desplegado.
 */
@Service
public class BankPackQueryService {

    private final AtomicReference<ResultadoDespliegue> actual = new AtomicReference<>(ResultadoDespliegue.vacio());
    private final BankPackRepository registrados;

    public BankPackQueryService(BankPackRepository registrados) {
        this.registrados = registrados;
    }

    /** El último despliegue, con los packs habilitados y los motivos de los deshabilitados. */
    public ResultadoDespliegue estado() {
        return actual.get();
    }

    /** El pack habilitado de un banco; vacío si no tiene pack o si quedó deshabilitado. */
    public Optional<PackDesplegado> packDe(String codigoBanco) {
        return Optional.ofNullable(actual.get().habilitados().get(codigoBanco));
    }

    /** El pack de liquidador habilitado con ese id de {@code bank_packs}: el sellado en un archivo o en una corrida. */
    public Optional<PackDesplegado> porId(long bankPackId) {
        return actual.get().habilitados().values().stream()
                .filter(pack -> pack.bankPackId() == bankPackId)
                .findFirst();
    }

    /**
     * La versión de un pack por su id de {@code bank_packs}, esté o no desplegado: la de un archivo validado con un pack
     * anterior (HC-08; AP-282). Sin id, «desconocido».
     */
    @Transactional(readOnly = true)
    public String versionDe(Long bankPackId) {
        if (bankPackId == null) {
            return "desconocido";
        }
        return registrados
                .findById(bankPackId)
                .map(BankPackFila::getPackVersion)
                .orElse("con id " + bankPackId);
    }

    /** El pack común, si quedó habilitado. */
    public Optional<PackDesplegado> comun() {
        return actual.get().comun();
    }

    /**
     * Las llaves de los niveles exactos de todos los liquidadores habilitados, sin repetir: en la contraparte común se
     * normalizan igual que en la liquidación, sin ceros a la izquierda (AP-188).
     */
    public List<String> llavesDeLosLiquidadores() {
        Set<String> llaves = new TreeSet<>();
        actual.get()
                .habilitados()
                .values()
                .forEach(pack -> llaves.addAll(pack.pack().llavesDeCruce()));
        return List.copyOf(llaves);
    }

    void reemplazar(ResultadoDespliegue resultado) {
        actual.set(resultado);
    }
}
