package com.veris.conciliacion.core.pack;

/**
 * Lo que identifica un pack desplegado y se sella en cada corrida (DOC-013 §3.1.6).
 *
 * @param bancoId código del banco, igual a la carpeta; vacío en el pack común
 * @param packVersion versión semántica del pack
 * @param gitCommit commit del que se cargó {@code config/}
 * @param packHash SHA-256 del contenido compilado, en hexadecimal en minúsculas
 * @param schemaVersion versión del esquema con la que se escribió el pack
 */
public record BankPackRef(String bancoId, String packVersion, String gitCommit, String packHash, int schemaVersion) {}
