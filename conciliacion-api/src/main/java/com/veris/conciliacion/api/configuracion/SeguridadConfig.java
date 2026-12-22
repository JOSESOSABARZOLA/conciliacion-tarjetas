package com.veris.conciliacion.api.configuracion;

import com.veris.conciliacion.api.web.comun.EscritorDeProblemas;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Seguridad del panel (DEC-020 a DEC-022, AP-185, AP-192):
 *
 * <ul>
 *   <li>Sesión en el servidor; la cookie {@code SESION} es {@code HttpOnly}, {@code Secure} y {@code SameSite=Strict}
 *       ({@code application.yml}; SEC-031).
 *   <li>Token antifalsificación en la cookie {@code XSRF-TOKEN} y la cabecera {@code X-XSRF-TOKEN} (PAP-06, opción A
 *       de AP-192), en toda acción que cambia datos.
 *   <li>Permisos por rol en el servidor, según {@code x-roles} del contrato; lo que no está permitido se niega
 *       (SEC-020).
 * </ul>
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SeguridadConfig {

    private static final String BASE = "/api/v1";
    /** Quienes operan: analista, contadora y administrador (AD¹ del contrato). */
    private static final String[] OPERAN = {"ANALISTA", "CONTADORA", "ADMIN"};
    /** Los cuatro roles de persona (SEC-021); {@code SISTEMA} no abre sesión (SEC-015). */
    private static final String[] CONSULTAN = {"ANALISTA", "CONTADORA", "AUDITOR", "ADMIN"};
    /** Quienes ven la auditoría: contadora, auditor y administrador; el analista no (SCR-017). */
    private static final String[] AUDITAN = {"CONTADORA", "AUDITOR", "ADMIN"};

    /** El token antifalsificación, legible por el panel para copiarlo en la cabecera. */
    @Bean
    public CookieCsrfTokenRepository repositorioCsrf() {
        CookieCsrfTokenRepository repositorio = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repositorio.setCookieCustomizer(
                cookie -> cookie.secure(true).sameSite("Strict").path("/"));
        return repositorio;
    }

    @Bean
    public SecurityContextRepository repositorioDeContexto() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain cadenaDeSeguridad(
            HttpSecurity http,
            CookieCsrfTokenRepository csrf,
            SecurityContextRepository contexto,
            EscritorDeProblemas problemas,
            PropiedadesPanel panel)
            throws Exception {
        // El panel compilado, cuando lo sirve la aplicación (DEC-075): sus archivos son públicos, como en cualquier
        // servidor web; los datos siguen detrás de la sesión, en /api
        RequestMatcher archivosDelPanel = peticion -> panel.activo()
                && HttpMethod.GET.matches(peticion.getMethod())
                && !peticion.getRequestURI().startsWith("/api/");
        http.authorizeHttpRequests(peticiones -> peticiones
                        .requestMatchers(archivosDelPanel)
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, BASE + "/auth/login")
                        .permitAll()
                        // Qué pide el panel para entrar (OPA-093; DEC-075)
                        .requestMatchers(HttpMethod.GET, BASE + "/auth/modo")
                        .permitAll()
                        // Los nombres, para todos (AP-231); la gestión de usuarios, solo el administrador (DEC-075)
                        .requestMatchers(HttpMethod.GET, BASE + "/usuarios/nombres")
                        .hasAnyRole(CONSULTAN)
                        .requestMatchers(BASE + "/usuarios", BASE + "/usuarios/*")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.POST, BASE + "/archivos", BASE + "/corridas", BASE + "/exportaciones")
                        .hasAnyRole(OPERAN)
                        .requestMatchers(HttpMethod.GET, BASE + "/exportaciones/*/archivo")
                        .hasAnyRole(OPERAN)
                        // El reporte para el liquidador sale de VERIS: solo quien opera (AP-276, D-T2)
                        .requestMatchers(HttpMethod.GET, BASE + "/cortes/*/reporte-banco.xlsx")
                        .hasAnyRole(OPERAN)
                        // Lo que no se concilió y lo que sí: los de AX llevan textos con datos personales (AP-401,
                        // AP-492)
                        .requestMatchers(
                                HttpMethod.GET,
                                BASE + "/cortes/*/rechazados-banco.xlsx",
                                BASE + "/cortes/*/pendientes-ax.xlsx",
                                BASE + "/cortes/*/procesados-ax.xlsx")
                        .hasAnyRole(OPERAN)
                        // El asiento de cobro (AP-494)
                        .requestMatchers(HttpMethod.GET, BASE + "/cortes/*/asiento-cobro.xlsx")
                        .hasAnyRole(OPERAN)
                        // La plantilla de apoyo (AP-403)
                        .requestMatchers(HttpMethod.GET, BASE + "/cortes/*/plantilla.xlsx")
                        .hasAnyRole(OPERAN)
                        // La exportación (AP-228): vista previa y transiciones del archivo
                        .requestMatchers(HttpMethod.POST, BASE + "/exportaciones/**")
                        .hasAnyRole(OPERAN)
                        // Provisional hasta Q-65 (AP-219)
                        .requestMatchers(HttpMethod.POST, BASE + "/archivos/*/anular")
                        .hasAnyRole(OPERAN)
                        // La bandeja de errores (AP-223): tratar y reprocesar
                        .requestMatchers(HttpMethod.POST, BASE + "/errores/acciones", BASE + "/cortes/*/reproceso")
                        .hasAnyRole(OPERAN)
                        .requestMatchers(HttpMethod.PATCH, BASE + "/errores/*")
                        .hasAnyRole(OPERAN)
                        // Los sobrantes (AP-225): derivar y devolver a errores
                        .requestMatchers(HttpMethod.POST, BASE + "/sobrantes/**")
                        .hasAnyRole(OPERAN)
                        // El estado de cuenta (AP-226): cruzar, confirmar y rechazar; decidir el pago entre varias
                        // acreditaciones (AP-296); confirmar en bloque las que cuadran (AP-372)
                        .requestMatchers(
                                HttpMethod.POST,
                                BASE + "/cortes/*/estado-cuenta/cruzar",
                                BASE + "/cortes/*/estado-cuenta/confirmar-exactos",
                                BASE + "/cruces-bancarios/**",
                                BASE + "/liquidaciones/*/decidir-acreditacion")
                        .hasAnyRole(OPERAN)
                        // Los cruces propuestos (AP-264): confirmar y rechazar
                        .requestMatchers(HttpMethod.POST, BASE + "/matches/**")
                        .hasAnyRole(OPERAN)
                        // La auditoría (AP-231): sin el analista
                        .requestMatchers(HttpMethod.GET, BASE + "/auditoria", BASE + "/auditoria/**")
                        .hasAnyRole(AUDITAN)
                        .requestMatchers(BASE + "/**")
                        .hasAnyRole(CONSULTAN)
                        .anyRequest()
                        .denyAll())
                .securityContext(seguridad -> seguridad.securityContextRepository(contexto))
                .csrf(antifalsificacion -> antifalsificacion
                        .csrfTokenRepository(csrf)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new FiltroCookieCsrf(), CsrfFilter.class)
                .addFilterAfter(new FiltroClavePorCambiar(problemas), AuthorizationFilter.class)
                .exceptionHandling(errores -> errores.authenticationEntryPoint((peticion, respuesta, error) ->
                                problemas.escribir(respuesta, 401, "SESION_REQUERIDA", "Inicie sesión para continuar"))
                        .accessDeniedHandler((peticion, respuesta, error) -> {
                            if (error instanceof CsrfException) {
                                problemas.escribir(
                                        respuesta,
                                        403,
                                        "CSRF_INVALIDO",
                                        "La petición no lleva un token antifalsificación válido: recargue la página");
                            } else {
                                problemas.escribir(
                                        respuesta, 403, "ROL_SIN_PERMISO", "Su rol no permite hacer esta acción");
                            }
                        }))
                .logout(salida -> salida.logoutUrl(BASE + "/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("SESION")
                        .logoutSuccessHandler((peticion, respuesta, autenticacion) -> {
                            if (autenticacion == null) {
                                problemas.escribir(respuesta, 401, "SESION_REQUERIDA", "No hay una sesión abierta");
                            } else {
                                respuesta.setStatus(HttpServletResponse.SC_NO_CONTENT);
                            }
                        }))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /**
     * Mientras el usuario de la sesión deba cambiar su contraseña (DEC-075: primer ingreso o contraseña temporal), la
     * API solo le deja ver quién es, el modo de acceso, cambiar la contraseña y salir: el resto responde {@code 403
     * CLAVE_POR_CAMBIAR}. Los archivos del panel se sirven igual.
     */
    static final class FiltroClavePorCambiar extends OncePerRequestFilter {

        private static final Set<String> PERMITIDAS = Set.of(
                "GET " + BASE + "/me",
                "GET " + BASE + "/auth/modo",
                "POST " + BASE + "/auth/clave",
                "POST " + BASE + "/auth/logout");

        private final EscritorDeProblemas problemas;

        FiltroClavePorCambiar(EscritorDeProblemas problemas) {
            this.problemas = problemas;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
                throws ServletException, IOException {
            Authentication autenticacion = SecurityContextHolder.getContextHolderStrategy()
                    .getContext()
                    .getAuthentication();
            String ruta = peticion.getRequestURI();
            if (autenticacion != null
                    && autenticacion.getPrincipal() instanceof UsuarioAutenticado usuario
                    && usuario.cambiarClave()
                    && ruta.startsWith(BASE + "/")
                    && !PERMITIDAS.contains(peticion.getMethod() + " " + ruta)) {
                problemas.escribir(respuesta, 403, "CLAVE_POR_CAMBIAR", "Cambie su contraseña para continuar");
                return;
            }
            cadena.doFilter(peticion, respuesta);
        }
    }

    /** Carga el token en cada petición para que la cookie {@code XSRF-TOKEN} llegue al panel antes de su primer cambio. */
    static final class FiltroCookieCsrf extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) peticion.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            cadena.doFilter(peticion, respuesta);
        }
    }
}
