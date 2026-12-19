package com.malphasos.malphasos.equipment.application.services.referenceStandard.commands;

import java.util.UUID;

/**
 * Subir el PDF del certificado de un patrón y, si se pide, leerlo (V77).
 *
 * @param nombreArchivo el nombre con que llegó, sin sanear
 * @param leer si se le pide a la IA que lo lea
 * @param sesion el {@code sub} de quien tiene la sesión, o nulo
 */
public record UploadCertificateCommand(UUID idPatron, byte[] contenido, String nombreArchivo, boolean leer, UUID sesion) {
}
