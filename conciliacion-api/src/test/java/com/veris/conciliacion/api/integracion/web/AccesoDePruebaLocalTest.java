package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.configuracion.UsuarioSinteticoLocal;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * El acceso de prueba con el perfil {@code local}, contra el servidor real, para ver las cookies tal como las recibe el
 * navegador (AP-192; DEC-020, DEC-021). Las cookies se llevan a mano: son {@code Secure} y el servidor de la prueba
 * escucha en HTTP.
 */
@Tag("integracion")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@ActiveProfiles("local")
@DisplayName("Acceso de prueba del perfil local (AP-192; DEC-020, DEC-021)")
class AccesoDePruebaLocalTest {

    private static final String SESION = "SESION";
    private static final String TOKEN = "XSRF-TOKEN";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @LocalServerPort
    private int puerto;

    private final HttpClient http = HttpClient.newHttpClient();

    /** Las cookies que guardaría el navegador. */
    private final Map<String, String> cookies = new LinkedHashMap<>();

    private HttpResponse<String> enviar(String metodo, String ruta, String cuerpo)
            throws IOException, InterruptedException {
        HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta))
                .method(
                        metodo,
                        cuerpo == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(cuerpo));
        if (cuerpo != null) {
            peticion.header("Content-Type", "application/json");
        }
        if (!cookies.isEmpty()) {
            peticion.header(
                    "Cookie",
                    cookies.entrySet().stream()
                            .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                            .collect(Collectors.joining("; ")));
        }
        if (!"GET".equals(metodo) && cookies.containsKey(TOKEN)) {
            peticion.header("X-XSRF-TOKEN", cookies.get(TOKEN));
        }
        HttpResponse<String> respuesta = http.send(peticion.build(), HttpResponse.BodyHandlers.ofString());
        respuesta.headers().allValues("Set-Cookie").forEach(this::guardar);
        return respuesta;
    }

    private void guardar(String cabecera) {
        String par = cabecera.split(";", 2)[0];
        String nombre = par.substring(0, par.indexOf('='));
        if (cabecera.toLowerCase(Locale.ROOT).contains("max-age=0")) {
            cookies.remove(nombre);
        } else {
            cookies.put(nombre, par.substring(par.indexOf('=') + 1));
        }
    }

    /** Los atributos de la última cookie con ese nombre que no la borra. */
    private static String atributos(HttpResponse<?> respuesta, String nombre) {
        List<String> cabeceras = respuesta.headers().allValues("Set-Cookie").stream()
                .filter(cabecera -> cabecera.startsWith(nombre + "="))
                .filter(cabecera -> !cabecera.toLowerCase(Locale.ROOT).contains("max-age=0"))
                .toList();
        assertThat(cabeceras).as("la respuesta da la cookie " + nombre).isNotEmpty();
        return cabeceras.getLast().toLowerCase(Locale.ROOT);
    }

    private static String login(String correo) {
        return "{\"email\": \"" + correo + "\"}";
    }

    @Test
    @DisplayName(
            "CP-SEC031-1 La sesión va en una cookie HttpOnly, Secure y SameSite=Strict, y el token, en otra que el panel lee")
    void cookies() throws Exception {
        HttpResponse<String> sinSesion = enviar("GET", "/api/v1/me", null);
        assertThat(sinSesion.statusCode()).isEqualTo(401);
        assertThat(atributos(sinSesion, TOKEN))
                .contains("secure")
                .contains("samesite=strict")
                .doesNotContain("httponly");

        HttpResponse<String> inicio = enviar("POST", "/api/v1/auth/login", login(UsuarioSinteticoLocal.CORREO));

        assertThat(inicio.statusCode()).isEqualTo(200);
        assertThat(inicio.body()).contains("\"rol\":\"ANALISTA\"").contains(UsuarioSinteticoLocal.CORREO);
        assertThat(atributos(inicio, SESION))
                .contains("httponly")
                .contains("secure")
                .contains("samesite=strict");
        assertThat(enviar("GET", "/api/v1/me", null).statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("CP-SEC032-1 y CP-SEC030-1 La sesión se renueva al iniciarla, y cerrarla la invalida en el servidor")
    void renovarYCerrar() throws Exception {
        enviar("GET", "/api/v1/me", null);
        enviar("POST", "/api/v1/auth/login", login(UsuarioSinteticoLocal.CORREO));
        String primera = cookies.get(SESION);
        enviar("GET", "/api/v1/me", null);

        enviar("POST", "/api/v1/auth/login", login(UsuarioSinteticoLocal.CORREO));
        String segunda = cookies.get(SESION);
        enviar("GET", "/api/v1/me", null);

        assertThat(segunda).isNotBlank().isNotEqualTo(primera);
        assertThat(enviar("POST", "/api/v1/auth/logout", null).statusCode()).isEqualTo(204);
        cookies.put(SESION, segunda);
        assertThat(enviar("GET", "/api/v1/me", null).statusCode())
                .as("la sesión cerrada ya no vale, aunque se reenvíe su cookie")
                .isEqualTo(401);
    }

    @Test
    @DisplayName("AP-233 En el perfil local, la contadora, el auditor y el administrador sintéticos entran con su rol")
    void unUsuarioPorRol() throws Exception {
        for (List<String> usuario : UsuarioSinteticoLocal.USUARIOS) {
            cookies.clear();
            enviar("GET", "/api/v1/me", null);
            HttpResponse<String> inicio = enviar("POST", "/api/v1/auth/login", login(usuario.get(0)));
            assertThat(inicio.statusCode()).isEqualTo(200);
            assertThat(inicio.body())
                    .contains("\"rol\":\"" + usuario.get(2) + "\"")
                    .contains(usuario.get(0));
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName(
            "CP-SEC101-1 El inicio de sesión, correcto o fallido, se registra sin el correo escrito, y cada petición"
                    + " con su ruta como plantilla, su estado y su duración (RLG-02, RLG-08)")
    void inicioDeSesionEnElRegistro(CapturedOutput salida) throws Exception {
        String desconocido = "registro-fallido@sintetico.invalid";
        enviar("GET", "/api/v1/me", null);

        assertThat(enviar("POST", "/api/v1/auth/login", login(desconocido)).statusCode())
                .isEqualTo(401);
        assertThat(enviar("POST", "/api/v1/auth/login", login(UsuarioSinteticoLocal.CORREO))
                        .statusCode())
                .isEqualTo(200);

        String peticionFallida = "Petición terminada (RLG-02): POST /api/v1/auth/login 401 en ";
        String peticionCorrecta = "Petición terminada (RLG-02): POST /api/v1/auth/login 200 en ";
        hasta(() -> salida.getOut().contains(peticionFallida) && salida.getOut().contains(peticionCorrecta));
        assertThat(salida.getOut())
                .contains("Inicio de sesión de prueba fallido (RLG-08)")
                .contains("Sesión de prueba abierta por el usuario")
                .contains(peticionFallida)
                .contains(peticionCorrecta)
                .doesNotContain(desconocido)
                .doesNotContain("registro-fallido")
                .doesNotContain(UsuarioSinteticoLocal.CORREO);
    }

    /** El registro de la petición se escribe al salir del filtro: puede llegar un instante después que la respuesta. */
    private static void hasta(BooleanSupplier condicion) throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofSeconds(10));
        while (!condicion.getAsBoolean() && Instant.now().isBefore(limite)) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    @Test
    @DisplayName("CP-SEC015-1 El usuario técnico SISTEMA y un correo desconocido no abren sesión")
    void sinCredenciales() throws Exception {
        enviar("GET", "/api/v1/me", null);
        for (String correo : List.of("sistema@local", "nadie@sintetico.invalid")) {
            HttpResponse<String> respuesta = enviar("POST", "/api/v1/auth/login", login(correo));
            assertThat(respuesta.statusCode()).isEqualTo(401);
            assertThat(respuesta.body()).contains("CREDENCIALES_NO_VALIDAS");
        }
    }
}
