package com.malphasos.malphasos.client.domain.client;

import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/** Teléfono de contacto de un cliente. Entidad interna del agregado {@link Client}. */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class PhoneClient {

    @EqualsAndHashCode.Include
    private final UUID id;

    private final String telefono;

    /**
     * Su posición entre los teléfonos del cliente, desde 1, en el orden de registro (V76; los anteriores, por la
     * transacción que escribió la fila). La pone {@link Client#addPhone} y no cambia: de ella sale cuáles son «los
     * dos primeros» que se imprimen cuando nadie ha escogido.
     */
    private final int orden;

    private boolean estadoActivo;

    /**
     * Si alguien lo escogió para salir en los documentos del cliente (V76). Lo pone {@link Client}, que cuida que no
     * haya más de dos; un teléfono retirado no queda escogido.
     */
    private boolean enDocumentos;

    private PhoneClient(UUID id, String telefono, int orden, boolean estadoActivo, boolean enDocumentos) {
        this.id = id;
        this.telefono = telefono;
        this.orden = orden;
        this.estadoActivo = estadoActivo;
        this.enDocumentos = enDocumentos;
    }

    static PhoneClient create(String telefono, int orden) {
        return new PhoneClient(UUID.randomUUID(), validar(telefono), validarOrden(orden), true, false);
    }

    public static PhoneClient rehydrate(
            UUID id, String telefono, int orden, boolean estadoActivo, boolean enDocumentos) {
        return new PhoneClient(id, telefono, orden, estadoActivo, enDocumentos);
    }

    /** Retirarlo le quita también la marca de los documentos (V76): un teléfono retirado no se imprime. */
    void deactivate() {
        this.estadoActivo = false;
        this.enDocumentos = false;
    }

    /** Lo escoge o lo deja de escoger para los documentos. Quién puede y cuántos lo decide {@link Client}. */
    void markForDocuments(boolean escogido) {
        this.enDocumentos = escogido;
    }

    private static String validar(String telefono) {
        if (telefono == null || telefono.isBlank()) {
            throw new IllegalArgumentException("Un telefono no puede estar vacio");
        }

        return telefono.trim();
    }

    /** La misma regla que {@code CHK_telefono_cliente_orden}: la primera posición es la 1. */
    private static int validarOrden(int orden) {
        if (orden < 1) {
            throw new IllegalArgumentException("La posicion de un telefono empieza en 1, y se recibio: " + orden);
        }

        return orden;
    }
}
