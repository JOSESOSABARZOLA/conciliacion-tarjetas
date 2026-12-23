# Imagen conciliacion-backend (TSK-039; DEC-075, AP-514): la aplicación, el panel compilado y los YAML de los packs, en
# una sola imagen y un solo puerto. Empaqueta lo ya construido y probado; no compila (regla de Docker).
# Se construye desde la raíz del repositorio con scripts/empaquetado/construir-imagen.sh, que antes ejecuta
# `mvn -B verify` y `ng build --configuration production`. El .dockerignore de la raíz deja entrar solo lo que copia.

# Temurin 21 JRE sobre Ubuntu 24.04, fijada por versión y huella (DEC-005, DEC-019). Cambiarla es N2.
FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7

# El commit del que vienen el código y los packs: se sella en cada pack desplegado (CONCILIACION_PACKS_COMMIT). No es un
# secreto. La versión y el commit van también en las etiquetas OCI (NAMING_CONVENTIONS §10).
ARG REVISION
ARG VERSION
LABEL org.opencontainers.image.title="conciliacion-backend" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.revision="${REVISION}"

# Usuario sin privilegios, con las carpetas de datos suyas; contenedor en UTC (regla de Docker; DEC-024)
RUN groupadd --system --gid 10001 conciliacion \
    && useradd --system --uid 10001 --gid conciliacion --no-create-home --shell /usr/sbin/nologin conciliacion \
    && mkdir -p /app /datos/almacen /datos/recepcion \
    && chown conciliacion:conciliacion /datos/almacen /datos/recepcion

WORKDIR /app
COPY --chown=root:root conciliacion-api/target/conciliacion-api-*.jar /app/conciliacion.jar
COPY --chown=root:root angular-workspace/dist/panel/browser/ /app/panel/
COPY --chown=root:root config/ /app/config/

# Lo que es fijo dentro de la imagen. Todo lo demás, y los secretos, llegan por variables de entorno al arrancar
# (docs/configuracion/variables.md); sin ellos la aplicación no arranca (SEC-072).
ENV TZ=UTC \
    LANG=C.UTF-8 \
    CONCILIACION_PANEL_RUTA=/app/panel \
    CONCILIACION_PACKS_RUTA=/app/config \
    CONCILIACION_PACKS_COMMIT=${REVISION} \
    CONCILIACION_ALMACEN_RUTA=/datos/almacen

USER 10001:10001
EXPOSE 8080
VOLUME ["/datos/almacen"]

# Viva si el panel responde: es público y no toca la base de datos (Actuator no está incluido todavía)
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
    CMD curl --fail --silent --output /dev/null http://127.0.0.1:8080/index.html || exit 1

# La memoria la fija el límite del contenedor: el 75 % para el heap
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+UseG1GC", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/conciliacion.jar"]
