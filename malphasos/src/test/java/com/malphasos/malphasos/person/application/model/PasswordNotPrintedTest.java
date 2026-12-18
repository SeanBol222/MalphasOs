package com.malphasos.malphasos.person.application.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.person.application.model.account.PersonCredentials;
import com.malphasos.malphasos.person.application.model.account.TemporaryCredentials;
import com.malphasos.malphasos.person.application.model.identity.PersonIdentityRequest;
import com.malphasos.malphasos.person.domain.person.Person;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La contraseña temporal que genera el sistema (2026-12-18) no sale al imprimir los objetos que la llevan: un
 * {@code toString()} acaba en un registro con cualquier {@code log} que lo nombre.
 */
class PasswordNotPrintedTest {

    /** Inventada; lo que importa es que no aparezca. */
    private static final String CONTRASENA = "Qwer-Tyui-Pasd-Fghj";

    @Test
    @DisplayName("lo que va a Keycloak no imprime la contraseña, y sí lo demás")
    void loQueVaAKeycloak() {
        PersonIdentityRequest pedido = PersonIdentityRequest.builder()
                .userName("ada")
                .email("ada@ejemplo.com")
                .firstName("Ada")
                .lastName("Lovelace")
                .password(CONTRASENA)
                .build();

        assertThat(pedido.toString())
                .doesNotContain(CONTRASENA)
                .contains("ada", "ada@ejemplo.com", "Ada", "Lovelace");
        assertThat(pedido.password()).isEqualTo(CONTRASENA);
    }

    @Test
    @DisplayName("lo que devuelve el servicio tampoco")
    void loQueDevuelveElServicio() {
        TemporaryCredentials credenciales = new TemporaryCredentials("ada", CONTRASENA);

        assertThat(credenciales.toString()).doesNotContain(CONTRASENA).contains("ada");
        assertThat(new PersonCredentials(new Person(), credenciales).toString()).doesNotContain(CONTRASENA);
    }
}
