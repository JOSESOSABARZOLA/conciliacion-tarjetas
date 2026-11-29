package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.persistencia.parametros.BankPackFila;
import com.veris.conciliacion.batch.persistencia.parametros.BankPackRepository;
import com.veris.conciliacion.core.pack.BankPack;
import com.veris.conciliacion.core.pack.BankPackRef;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registra cada pack desplegado en {@code bank_packs}, el espejo del despliegue, con una transacción por pack
 * (BACKEND_COMPONENT_DESIGN §3.6).
 */
@Service
public class BankPackService {

    static final String ACCION_DESPLEGADO = "PACK_DESPLEGADO";
    private static final String TABLA = "bank_packs";

    private final BankPackRepository packs;
    private final AuditoriaService auditoria;

    public BankPackService(BankPackRepository packs, AuditoriaService auditoria) {
        this.packs = packs;
        this.auditoria = auditoria;
    }

    /**
     * La fila del pack. Si su huella ya está desplegada, la reutiliza sin escribir nada; si es nueva, inserta la fila
     * y registra {@code PACK_DESPLEGADO}.
     *
     * @param bancoId el banco del pack; vacío en el pack común
     * @throws VersionDePackRepetida si ya hay un pack con la misma versión y otro contenido
     */
    @Transactional
    public long registrar(BankPack pack, Optional<Long> bancoId) {
        BankPackRef ref = pack.ref();
        Optional<BankPackFila> existente = packs.findByPackHash(ref.packHash());
        if (existente.isPresent()) {
            return existente.get().getId();
        }
        boolean versionOcupada = bancoId.isPresent()
                ? packs.existsByBancoIdAndPackVersion(bancoId.get(), ref.packVersion())
                : packs.existsByBancoIdIsNullAndPackVersion(ref.packVersion());
        if (versionOcupada) {
            throw new VersionDePackRepetida(ref.packVersion());
        }
        BankPackFila fila = packs.save(new BankPackFila(
                pack.ambito().name(),
                bancoId.orElse(null),
                ref.packVersion(),
                ref.gitCommit(),
                ref.packHash(),
                ref.schemaVersion(),
                pack.config()));
        auditoria.registrarDelSistema(
                ACCION_DESPLEGADO,
                TABLA,
                fila.getId(),
                Map.of(
                        "ambito", pack.ambito().name(),
                        "banco", ref.bancoId() == null ? "" : ref.bancoId(),
                        "pack_version", ref.packVersion(),
                        "pack_hash", ref.packHash(),
                        "git_commit", ref.gitCommit(),
                        "modo", pack.modo().name()));
        return fila.getId();
    }
}
