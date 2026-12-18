package com.malphasos.malphasos.client.domain.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DocumentContactsTest {

    @Test
    @DisplayName("en un documento caben dos de cada clase: correos desde el 2026-12-11, telefonos desde V76")
    void caben() {
        assertThat(DocumentContacts.MAXIMO).isEqualTo(2);
    }

    @Test
    @DisplayName("de una lista larga quedan los dos primeros, en su orden")
    void losDosPrimeros() {
        assertThat(DocumentContacts.primeros(List.of("a", "b", "c", "d"))).containsExactly("a", "b");
    }

    @Test
    @DisplayName("una lista de dos, de uno o vacia queda como esta")
    void listasCortas() {
        assertThat(DocumentContacts.primeros(List.of("a", "b"))).containsExactly("a", "b");
        assertThat(DocumentContacts.primeros(List.of("a"))).containsExactly("a");
        assertThat(DocumentContacts.primeros(List.of())).isEmpty();
    }

    @Test
    @DisplayName("lo que devuelve no depende de la lista que recibio")
    void copia() {
        List<String> original = new ArrayList<>(List.of("a", "b", "c"));
        List<String> primeros = DocumentContacts.primeros(original);

        original.set(0, "z");

        assertThat(primeros).containsExactly("a", "b");
    }

    @Test
    @DisplayName("sin ninguno escogido salen los dos primeros (V76)")
    void sinEscogidos() {
        assertThat(DocumentContacts.paraDocumentos(List.of("a", "b", "c"), x -> false)).containsExactly("a", "b");
    }

    @Test
    @DisplayName("con alguno escogido salen solo los escogidos, en su orden (V76)")
    void conEscogidos() {
        assertThat(DocumentContacts.paraDocumentos(List.of("a", "b", "c"), "c"::equals)).containsExactly("c");
        assertThat(DocumentContacts.paraDocumentos(List.of("a", "b", "c"), x -> !x.equals("b")))
                .containsExactly("a", "c");
    }

    @Test
    @DisplayName("mas de dos escogidos se recortan a los dos primeros de ellos (V76)")
    void escogidosDeMas() {
        assertThat(DocumentContacts.paraDocumentos(List.of("a", "b", "c", "d"), x -> !x.equals("a")))
                .containsExactly("b", "c");
    }

    @Test
    @DisplayName("una lista vacia da una vacia (V76)")
    void vacia() {
        assertThat(DocumentContacts.paraDocumentos(List.<String>of(), x -> true)).isEmpty();
    }
}
