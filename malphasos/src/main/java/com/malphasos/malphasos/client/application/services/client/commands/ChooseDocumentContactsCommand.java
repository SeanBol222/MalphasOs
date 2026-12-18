package com.malphasos.malphasos.client.application.services.client.commands;

import java.util.List;
import java.util.UUID;

/**
 * Qué teléfonos y qué correos del cliente salen en sus documentos (V76). Reemplaza la elección entera; una lista
 * vacía es que nadie escoge esa clase de contacto, y salen los dos primeros.
 */
public record ChooseDocumentContactsCommand(UUID idCliente, List<UUID> idsTelefonos, List<UUID> idsCorreos) {
}
