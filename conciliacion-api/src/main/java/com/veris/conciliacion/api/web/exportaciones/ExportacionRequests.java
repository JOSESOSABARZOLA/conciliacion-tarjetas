package com.veris.conciliacion.api.web.exportaciones;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Los cuerpos de las transiciones de un archivo al ERP (EST-07; OPA-044 a OPA-046). */
public final class ExportacionRequests {

    private ExportacionRequests() {}

    /** El documento con que el ERP contabilizó el archivo. */
    public record DocumentoRequest(
            @NotBlank(message = "es obligatorio") @Size(max = 100, message = "admite hasta 100 caracteres")
            String numeroDocumentoErp,

            @NotNull(message = "es obligatoria") LocalDate fechaImportacion) {}

    /** Por qué el ERP rechazó el archivo. */
    public record RechazoRequest(
            @NotBlank(message = "es obligatorio") @Size(max = 1000, message = "admite hasta 1000 caracteres")
            String errorDetalle) {}

    /** Por qué se anula, y la confirmación de que el ERP no lo importó (AP-228). */
    public record AnulacionRequest(
            @NotBlank(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 caracteres")
            String motivo,

            @NotNull(message = "es obligatoria") Boolean confirmaNoImportadaEnErp) {}
}
