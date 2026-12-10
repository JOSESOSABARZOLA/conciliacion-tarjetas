package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaService;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anula un archivo de punta a punta (AP-321): si se anula es porque algo está mal, y ya no se usa para nada. La ingesta
 * anula los archivos y retira lo que cargó de ellos; los vales, las liquidaciones, los errores y los cruces bancarios
 * que salieron de ellos los retira cada servicio dueño, todo en una transacción. No escribe nada por su cuenta
 * (DEC-057).
 */
@Service
public class AnulacionService {

    private static final Logger LOG = LoggerFactory.getLogger(AnulacionService.class);

    private final IngestaService ingesta;
    private final LiquidacionQueryService liquidacionesConsulta;
    private final EstadoVoucherService vales;
    private final LiquidacionService liquidaciones;
    private final ErrorConciliacionService errores;
    private final EstadoDeCuentaService estadoDeCuenta;

    public AnulacionService(
            IngestaService ingesta,
            LiquidacionQueryService liquidacionesConsulta,
            EstadoVoucherService vales,
            LiquidacionService liquidaciones,
            ErrorConciliacionService errores,
            EstadoDeCuentaService estadoDeCuenta) {
        this.ingesta = ingesta;
        this.liquidacionesConsulta = liquidacionesConsulta;
        this.vales = vales;
        this.liquidaciones = liquidaciones;
        this.errores = errores;
        this.estadoDeCuenta = estadoDeCuenta;
    }

    /**
     * Anula el archivo y los que salieron de él, con lo que se cargó de ellos. Si algo no se puede anular, no se anula
     * nada.
     *
     * @throws java.util.NoSuchElementException si el archivo no existe
     * @throws ArchivoNoAnulable si ya lo usó una corrida completada o tiene un cruce bancario confirmado
     * @throws com.veris.conciliacion.core.comun.TransicionInvalida si alguno está en un estado que no se anula
     */
    @Transactional
    public void anular(long archivoId, String motivo, long usuarioId) {
        List<Long> archivos = ingesta.anular(archivoId, motivo, usuarioId);
        if (liquidacionesConsulta.algunaConciliadaConBanco(archivos)) {
            throw ArchivoNoAnulable.porCruceConfirmado(archivoId);
        }
        int anulados = vales.anularDeArchivos(archivos);
        int descartados = errores.descartarDeArchivosAnulados(archivos, "Se anuló su archivo: " + motivo, usuarioId);
        int liquidacionesAnuladas = liquidaciones.anularDeArchivos(archivos);
        int retirados =
                estadoDeCuenta.retirarCrucesDeArchivosAnulados(archivos, "Se anuló el archivo: " + motivo, usuarioId);
        LOG.info(
                "Archivo {} anulado con {} archivos: {} vales y {} liquidaciones anulados, {} errores descartados y {}"
                        + " cruces bancarios retirados",
                archivoId,
                archivos.size(),
                anulados,
                liquidacionesAnuladas,
                descartados,
                retirados);
    }
}
