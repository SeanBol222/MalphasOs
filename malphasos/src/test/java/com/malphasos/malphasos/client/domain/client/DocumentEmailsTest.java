package com.malphasos.malphasos.client.domain.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DocumentEmailsTest {

    @Test
    @DisplayName("en un documento caben dos correos, decidido por el usuario el 2026-12-11")
    void caben() {
        assertThat(DocumentEmails.MAXIMO).isEqualTo(2);
    }

    @Test
    @DisplayName("de una lista larga quedan los dos primeros, en su orden")
    void losDosPrimeros() {
        assertThat(DocumentEmails.primeros(List.of("a", "b", "c", "d"))).containsExactly("a", "b");
    }

    @Test
    @DisplayName("una lista de dos, de uno o vacia queda como esta")
    void listasCortas() {
        assertThat(DocumentEmails.primeros(List.of("a", "b"))).containsExactly("a", "b");
        assertThat(DocumentEmails.primeros(List.of("a"))).containsExactly("a");
        assertThat(DocumentEmails.primeros(List.of())).isEmpty();
    }

    @Test
    @DisplayName("una lista nula no tiene correos que mostrar")
    void nula() {
        assertThat(DocumentEmails.primeros(null)).isEmpty();
    }

    @Test
    @DisplayName("lo que devuelve no depende de la lista que recibio")
    void copia() {
        List<String> original = new ArrayList<>(List.of("a", "b", "c"));
        List<String> primeros = DocumentEmails.primeros(original);

        original.set(0, "z");

        assertThat(primeros).containsExactly("a", "b");
    }
}
