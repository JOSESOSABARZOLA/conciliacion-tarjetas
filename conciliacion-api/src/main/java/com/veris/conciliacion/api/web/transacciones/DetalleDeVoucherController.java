package com.veris.conciliacion.api.web.transacciones;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.batch.aplicacion.voucher.DetalleDeVoucherQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * El detalle de un voucher (SCR-007; OPA-086; HU-051; AP-302): contra qué cruzó, con qué regla y qué le pasó. Lo ven los
 * cuatro roles; los permisos, en la configuración de seguridad.
 */
@RestController
public class DetalleDeVoucherController {

    private final DetalleDeVoucherQueryService detalles;

    public DetalleDeVoucherController(DetalleDeVoucherQueryService detalles) {
        this.detalles = detalles;
    }

    @GetMapping("/api/v1/transacciones/{id}")
    public DetalleDeVoucherResponse detalle(@PathVariable("id") long transaccionId) {
        return detalles.detalle(transaccionId)
                .map(DetalleDeVoucherResponse::de)
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el voucher " + transaccionId));
    }
}
