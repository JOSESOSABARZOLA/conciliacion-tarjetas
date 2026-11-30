package com.veris.conciliacion.batch.aplicacion.parametros;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;

/**
 * Los packs desplegados en esta instancia, en memoria: se compilan una vez por despliegue (DOC-013 §3.1.6). Solo lee.
 */
@Service
public class BankPackQueryService {

    private final AtomicReference<ResultadoDespliegue> actual = new AtomicReference<>(ResultadoDespliegue.vacio());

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
                .forEach(pack -> llaves.addAll(pack.pack().llavesExactas()));
        return List.copyOf(llaves);
    }

    void reemplazar(ResultadoDespliegue resultado) {
        actual.set(resultado);
    }
}
