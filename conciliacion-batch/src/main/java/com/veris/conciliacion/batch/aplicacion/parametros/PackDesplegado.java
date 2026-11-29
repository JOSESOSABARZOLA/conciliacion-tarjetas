package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.core.pack.BankPack;

/**
 * Un pack habilitado y su fila en {@code bank_packs}, la que sellan los archivos y las corridas.
 *
 * @param bankPackId identificador de la fila espejo
 * @param pack el pack validado y compilado
 */
public record PackDesplegado(long bankPackId, BankPack pack) {}
