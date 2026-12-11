package com.malphasos.malphasos.client.domain.client;

import java.util.List;

/**
 * Cuántos correos del cliente salen en un documento: como mucho dos (2026-12-11, decidido por el usuario).
 *
 * <p>La regla vive aquí, en un solo sitio, y de aquí la toman la hoja de vida, el informe que se compone y se
 * congela al cerrar, y el informe ya cerrado cuando se vuelve a imprimir. No va en el esquema: un cliente puede
 * tener diez correos de contacto, y el tope es de lo que se imprime, no de lo que se guarda.
 *
 * <p>Cuáles son «los dos primeros» lo dice quien llama: {@link Client#documentEmails()} toma los vigentes por su
 * posición (V72), y un informe cerrado, los primeros de la lista que congeló.
 */
public final class DocumentEmails {

    /** Los correos que caben en un documento. */
    public static final int MAXIMO = 2;

    private DocumentEmails() {
    }

    /**
     * Los primeros {@link #MAXIMO} de una lista ya ordenada. Nunca la recibe nula: el agregado {@link Client}
     * siempre tiene su lista, y el bloque del cliente de un informe cambia un nulo por una lista vacía al
     * construirse.
     */
    public static <T> List<T> primeros(List<T> ordenados) {
        return List.copyOf(ordenados.subList(0, Math.min(MAXIMO, ordenados.size())));
    }
}
