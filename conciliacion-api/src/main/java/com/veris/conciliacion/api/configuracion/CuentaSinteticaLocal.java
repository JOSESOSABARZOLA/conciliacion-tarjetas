package com.veris.conciliacion.api.configuracion;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Solo en el perfil {@code local}: da de alta una cuenta sintética del banco receptor de Diners, para cargar el estado
 * de cuenta sintético (AP-226). No es una cuenta real. Fuera de {@code local}, la cuenta la registran las semillas
 * (AP-540).
 */
@Component
@Profile("local")
public class CuentaSinteticaLocal implements ApplicationRunner {

    public static final String BANCO_RECEPTOR = "pichincha";
    public static final String NUMERO = "CTA-SINTETICA-0001";

    private static final Logger LOG = LoggerFactory.getLogger(CuentaSinteticaLocal.class);

    private final CatalogoQueryService catalogos;
    private final CatalogoService catalogo;

    public CuentaSinteticaLocal(CatalogoQueryService catalogos, CatalogoService catalogo) {
        this.catalogos = catalogos;
        this.catalogo = catalogo;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        catalogos.idDeBanco(BANCO_RECEPTOR).ifPresent(banco -> {
            long cuenta = catalogo.asegurarCuenta(banco, NUMERO, "Cuenta sintética del perfil local (AP-226)");
            LOG.info("Perfil local: cuenta sintética {} del banco receptor {}", cuenta, BANCO_RECEPTOR);
        });
    }
}
