---
paths:
  - "conciliacion-*/**"
  - "config/**"
---

# Backend y packs

- **Núcleo** (`conciliacion-core`): sin Spring, sin JPA ni JDBC, sin nombres de bancos.
- **Dinero:** `BigDecimal` con escala 2 y `RoundingMode` explícito; `new BigDecimal(String)`; `compareTo`. Nunca `double` ni `float` en importes. Tipo `Money` del núcleo.
- **Fechas:** `java.time` con `ZoneId.of("America/Guayaquil")`, a través del puerto `Reloj`; servidores en UTC; nunca `Date`, `Calendar` ni `SimpleDateFormat`.
- **Servicios:** `<Area>Service` y `<Area>QueryService` en `batch/aplicacion/`; transacciones en los servicios, nunca en los controladores.
- **DTO:** `record`, con los nombres del contrato; validación con `jakarta.validation`; campos desconocidos rechazados; importes como texto, convertidos a `Money` en el controlador.
- **Configuración:** propiedades bajo `conciliacion.`, validadas al arrancar; la aplicación no arranca si falta un secreto. Ningún valor inventado.
- **Accesos externos:** límites de tiempo, reintentos solo en lecturas idempotentes, identificador de correlación (DEC-026 a DEC-028). Nada con efecto contable se reintenta solo.
- **Archivos de entrada:** no confiables (DEC-014): tamaño máximo, ZIP acotado, nombres que nunca son rutas, Excel sin entidades externas ni fórmulas, tipo comprobado por contenido.
- **Packs:** sin código; `banco.id` igual a la carpeta; un pack inválido rompe la construcción; un `POR_CONFIRMAR` en un campo crítico impide pasarlo a producción.
- **Registros:** JSON, con el identificador de corrida; sin datos personales ni `System.out`.
