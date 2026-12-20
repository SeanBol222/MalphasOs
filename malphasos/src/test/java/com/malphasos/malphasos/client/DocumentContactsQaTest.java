package com.malphasos.malphasos.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.EmailClient;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Los contactos de los documentos (V76, R7 a R9) en lo que la segunda ronda completa encontró sin prueba (QA,
 * 2026-12-20): un correo nuevo no entra escogido y la lista de teléfonos es obligatoria en el cuerpo. Datos inventados.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DocumentContactsQaTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("un correo nuevo no entra escogido: sin elección siguen saliendo los dos primeros")
    void correoNuevoSinEscoger() {
        Client cliente = Client.create("900123456", IdentificationType.NIT_JURIDICO, "Hospital de ejemplo", null);
        cliente.addEmail("primero@ejemplo.com");
        cliente.addEmail("segundo@ejemplo.com");

        EmailClient tercero = cliente.addEmail("tercero@ejemplo.com");

        assertThat(tercero.isEnDocumentos()).isFalse();
        assertThat(cliente.documentEmails()).extracting(EmailClient::getCorreo)
                .containsExactly("primero@ejemplo.com", "segundo@ejemplo.com");
    }

    @Test
    @DisplayName("escoger sin la lista de teléfonos responde 400 con su mensaje, antes de buscar al cliente")
    void sinTelefonos() throws Exception {
        mockMvc.perform(patch("/v1/api/clients/" + UUID.randomUUID() + "/document-contacts")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"idsCorreos\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details",
                        Matchers.hasItem("idsTelefonos es obligatorio; una lista vacia es que nadie escoge")));
    }

    @Test
    @DisplayName("escoger sin la lista de correos responde 400 con su mensaje, antes de buscar al cliente")
    void sinCorreos() throws Exception {
        mockMvc.perform(patch("/v1/api/clients/" + UUID.randomUUID() + "/document-contacts")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"idsTelefonos\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details",
                        Matchers.hasItem("idsCorreos es obligatorio; una lista vacia es que nadie escoge")));
    }
}
