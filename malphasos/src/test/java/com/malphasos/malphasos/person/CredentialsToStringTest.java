package com.malphasos.malphasos.person;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.person.infrastructure.input.model.response.PersonCredentialsResponse;
import com.malphasos.malphasos.person.infrastructure.input.model.response.PersonResponse;
import com.malphasos.malphasos.person.infrastructure.input.model.response.TemporaryPasswordResponse;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Las dos respuestas del API que llevan la contraseña temporal generada (2026-12-18) no la muestran al
 * imprimirse (R2): un {@code log} que imprima la respuesta, o un mensaje de AssertJ, no debe dejarla escrita. El
 * usuario sí sale, que es lo que sirve para leer un registro. Lo que va a Keycloak y lo que devuelve el servicio
 * lo vigila {@code PasswordNotPrintedTest}; esta clase cubre la capa REST, que aquella no nombra.
 */
class CredentialsToStringTest {

    private static final String TEMPORAL = "Wxyz-Kmnp-Qrst-Uv23";

    @Test
    @DisplayName("PersonCredentialsResponse no imprime la contraseña, pero sí el usuario")
    void respuestaDeAlta() {
        PersonResponse persona = PersonResponse.builder()
                .identificador(UUID.randomUUID()).cedula("1234567890").primerNombre("Grace").build();
        PersonCredentialsResponse respuesta = new PersonCredentialsResponse(persona, "ghopper", TEMPORAL);

        assertThat(respuesta.toString()).doesNotContain(TEMPORAL).contains("ghopper");
        assertThat(respuesta.passwordTemporal()).isEqualTo(TEMPORAL);
    }

    @Test
    @DisplayName("TemporaryPasswordResponse no imprime la contraseña, pero sí el usuario")
    void respuestaDeRestablecer() {
        TemporaryPasswordResponse respuesta = new TemporaryPasswordResponse("ghopper", TEMPORAL);

        assertThat(respuesta.toString()).doesNotContain(TEMPORAL).contains("ghopper");
        assertThat(respuesta.passwordTemporal()).isEqualTo(TEMPORAL);
    }
}
