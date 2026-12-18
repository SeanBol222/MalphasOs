package com.malphasos.malphasos.client.domain.client;

import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Correo de contacto de un cliente. Entidad interna del agregado {@link Client}: no se accede a
 * ella desde fuera ni tiene sentido por su cuenta.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class EmailClient {

    @EqualsAndHashCode.Include
    private final UUID id;

    private final String correo;

    /**
     * Su posición entre los correos del cliente, desde 1, en el orden de registro; los anteriores a V72, en el
     * orden en que los imprimía su último informe (V72). La pone {@link Client#addEmail} y no cambia: de ella
     * sale cuáles son «los dos primeros» que se imprimen.
     */
    private final int orden;

    private boolean estadoActivo;

    /**
     * Si alguien lo escogió para salir en los documentos del cliente (V76). Lo pone {@link Client}, que cuida que no
     * haya más de dos; un correo retirado no queda escogido.
     */
    private boolean enDocumentos;

    private EmailClient(UUID id, String correo, int orden, boolean estadoActivo, boolean enDocumentos) {
        this.id = id;
        this.correo = correo;
        this.orden = orden;
        this.estadoActivo = estadoActivo;
        this.enDocumentos = enDocumentos;
    }

    static EmailClient create(String correo, int orden) {
        return new EmailClient(UUID.randomUUID(), validar(correo), validarOrden(orden), true, false);
    }

    public static EmailClient rehydrate(
            UUID id, String correo, int orden, boolean estadoActivo, boolean enDocumentos) {
        return new EmailClient(id, correo, orden, estadoActivo, enDocumentos);
    }

    /** Retirarlo le quita también la marca de los documentos (V76): un correo retirado no se imprime. */
    void deactivate() {
        this.estadoActivo = false;
        this.enDocumentos = false;
    }

    /** Lo escoge o lo deja de escoger para los documentos. Quién puede y cuántos lo decide {@link Client}. */
    void markForDocuments(boolean escogido) {
        this.enDocumentos = escogido;
    }

    private static String validar(String correo) {
        if (correo == null || correo.isBlank()) {
            throw new IllegalArgumentException("Un correo no puede estar vacio");
        }
        if (!correo.contains("@")) {
            throw new IllegalArgumentException("Un correo necesita una arroba: " + correo);
        }

        return correo.trim();
    }

    /** La misma regla que {@code CHK_correo_cliente_orden}: la primera posición es la 1. */
    private static int validarOrden(int orden) {
        if (orden < 1) {
            throw new IllegalArgumentException("La posicion de un correo empieza en 1, y se recibio: " + orden);
        }

        return orden;
    }
}
