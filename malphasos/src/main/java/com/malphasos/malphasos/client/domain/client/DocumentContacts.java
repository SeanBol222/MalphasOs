package com.malphasos.malphasos.client.domain.client;

import java.util.List;
import java.util.function.Predicate;

/**
 * Cuántos teléfonos y cuántos correos del cliente salen en un documento: como mucho dos de cada clase. Los correos
 * desde el 2026-12-11; los teléfonos desde V76 (2026-12-17), ambos decididos por el usuario. Se llamaba
 * {@code DocumentEmails} hasta que los teléfonos siguieron la misma regla.
 *
 * <p>La regla vive aquí, en un solo sitio, y de aquí la toman el agregado al decir qué contactos escogió, la hoja
 * de vida, el informe que se compone y se congela al cerrar, y el informe ya cerrado cuando se vuelve a imprimir.
 * No va en el esquema: un cliente puede tener diez correos de contacto, y el tope es de lo que se imprime, no de lo
 * que se guarda.
 *
 * <p>Cuáles son «los primeros» lo dice quien llama: {@link Client#documentEmails()} y
 * {@link Client#documentPhones()} toman los vigentes por su posición (V72, V76), y un informe cerrado antes de V72,
 * los primeros de la lista que congeló.
 */
public final class DocumentContacts {

    /** Los contactos de cada clase que caben en un documento, y los que se pueden escoger. */
    public static final int MAXIMO = 2;

    private DocumentContacts() {
    }

    /**
     * Los primeros {@link #MAXIMO} de una lista ya ordenada. Nunca la recibe nula: el agregado {@link Client}
     * siempre tiene sus listas, y el bloque del cliente de un informe cambia un nulo por una lista vacía al
     * construirse.
     */
    public static <T> List<T> primeros(List<T> ordenados) {
        return List.copyOf(ordenados.subList(0, Math.min(MAXIMO, ordenados.size())));
    }

    /**
     * Los que salen en los documentos (V76): los escogidos, y si no hay ninguno escogido, los primeros. Se recorta
     * también lo escogido: el agregado no deja escoger más de {@link #MAXIMO}, pero dos elecciones a la vez sobre el
     * mismo cliente podrían dejar marcados más, y el papel no debe enterarse.
     *
     * @param vigentesOrdenados los contactos vigentes de una clase, por su posición
     */
    public static <T> List<T> paraDocumentos(List<T> vigentesOrdenados, Predicate<T> escogido) {
        List<T> escogidos = vigentesOrdenados.stream().filter(escogido).toList();

        return primeros(escogidos.isEmpty() ? vigentesOrdenados : escogidos);
    }
}
