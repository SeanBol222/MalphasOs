package com.malphasos.malphasos.client.application.ports.input;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Qué teléfonos y correos de un cliente salen hoy en sus documentos (V76, 2026-12-17).
 *
 * <p>Existe para el informe ya cerrado: decidido por el usuario, al imprimirse lleva los contactos escogidos hoy, no
 * los del día del cierre, sin reescribir lo que congeló. El informe que se compone y la hoja de vida no lo
 * necesitan: leen el cliente entero y le piden {@code documentPhones()} y {@code documentEmails()}.
 *
 * <p>Es el mismo patrón que {@link ClientSupervisorPort}: una superficie mínima hacia un módulo que ya dependía de
 * este. Quien pregunta solo recibe textos.
 */
public interface ClientDocumentContactsPort {

    /**
     * Los contactos de los documentos del cliente, o vacío si el cliente no existe. Un cliente retirado también los
     * tiene: sus informes se siguen imprimiendo.
     */
    Optional<DocumentContactsOf> contactsOf(UUID idCliente);

    /**
     * Como mucho dos de cada clase, en su orden: los escogidos o, si no hay ninguno escogido, los dos primeros
     * vigentes.
     */
    record DocumentContactsOf(List<String> telefonos, List<String> correos) {

        public DocumentContactsOf {
            telefonos = List.copyOf(telefonos);
            correos = List.copyOf(correos);
        }
    }
}
