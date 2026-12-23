package com.veris.conciliacion.api.acceso;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.core.puertos.Reloj;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Las cuentas propias provisionales de {@code staging} y {@code prod} (DEC-075, DEC-076). El perfil {@code local} no
 * las tiene: conserva el acceso de prueba sin contraseña (AP-192), y las pruebas que no usan perfil tampoco (P-04). Sus
 * propiedades las registra {@code @ConfigurationPropertiesScan}, con el mismo perfil.
 */
@Configuration
@Profile({"staging", "prod"})
public class CuentasPropiasConfig {

    /** Identificador del algoritmo en el prefijo de cada huella: {@code {argon2}…} (DEC-076 §2.3). */
    static final String ARGON2 = "argon2";

    /** Los mínimos de OWASP para Argon2id (DEC-076 §2.2): memoria en KiB. */
    static final int SAL = 16;

    static final int HUELLA = 32;
    static final int PARALELISMO = 1;
    static final int MEMORIA_KIB = 19_456;
    static final int ITERACIONES = 2;

    @Bean
    public PasswordEncoder codificadorDeClaves() {
        return new DelegatingPasswordEncoder(
                ARGON2, Map.of(ARGON2, new Argon2PasswordEncoder(SAL, HUELLA, PARALELISMO, MEMORIA_KIB, ITERACIONES)));
    }

    @Bean
    public GestorDeClaves gestorDeClaves(PasswordEncoder codificadorDeClaves, PropiedadesAcceso propiedades) {
        return new GestorDeClaves(codificadorDeClaves, propiedades);
    }

    @Bean
    public CuentasDeAcceso cuentasDeAcceso(UsuarioQueryService consultas, UsuarioService usuarios, Reloj reloj) {
        return new CuentasDeAcceso(consultas, usuarios, reloj);
    }

    @Bean
    public AuthenticationManager autenticador(CuentasDeAcceso cuentas, PasswordEncoder codificadorDeClaves) {
        DaoAuthenticationProvider proveedor = new DaoAuthenticationProvider(cuentas);
        proveedor.setPasswordEncoder(codificadorDeClaves);
        proveedor.setUserDetailsPasswordService(cuentas);
        return new ProviderManager(proveedor);
    }

    @Bean
    public AdministradorInicial administradorInicial(
            PropiedadesAdministradorInicial propiedades,
            GestorDeClaves claves,
            UsuarioQueryService consultas,
            UsuarioService usuarios) {
        return new AdministradorInicial(propiedades, claves, consultas, usuarios);
    }

    @Bean
    public RecuperacionDelAdministrador recuperacionDelAdministrador(
            PropiedadesRecuperacionDelAdministrador propiedades,
            GestorDeClaves claves,
            UsuarioService usuarios,
            Reloj reloj) {
        return new RecuperacionDelAdministrador(propiedades, claves, usuarios, reloj);
    }
}
