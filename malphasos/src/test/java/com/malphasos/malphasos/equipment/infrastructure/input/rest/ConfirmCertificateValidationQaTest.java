package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.UUID;
import java.util.stream.Stream;
import org.hamcrest.Matchers;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * El cuerpo de confirmar un certificado se valida antes de llegar al servicio (QA, segunda ronda completa,
 * 2026-12-20): cada regla del contrato responde 400 con su mensaje, en vez de un 404, un 500 o de seguir adelante. El
 * patrón ni siquiera existe: no se llega a buscarlo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ConfirmCertificateValidationQaTest {

    @Autowired private MockMvc mockMvc;

    private static final String LECTURA = UUID.randomUUID().toString();
    private static final String UNIDAD = UUID.randomUUID().toString();

    private static String cuerpo(String idLectura, String certificado, String empresa, String vence,
                                 String incertidumbres, String serieConfirmada) {
        return """
                {"idLectura": %s, "certificado": %s, "empresaCalibradora": %s, "vencimientoCertificado": %s,
                 "incertidumbres": %s, "serieConfirmada": %s}
                """.formatted(idLectura, certificado, empresa, vence, incertidumbres, serieConfirmada);
    }

    private static String u(String idUnidad) {
        return "{\"idUnidad\": " + idUnidad + ", \"incertidumbre\": 0.3, \"factorCobertura\": 2}";
    }

    static Stream<Arguments> invalidos() {
        String lectura = "\"" + LECTURA + "\"";
        String unidad = "\"" + UNIDAD + "\"";
        String cincuentaYUna = String.join(",", Stream.generate(() -> u("\"" + UUID.randomUUID() + "\""))
                .limit(51).toList());
        return Stream.of(
                Arguments.of(cuerpo("null", "\"C-1\"", "null", "\"2027-01-31\"", "[]", "false"),
                        "La lectura es obligatoria"),
                Arguments.of(cuerpo(lectura, "\"  \"", "null", "\"2027-01-31\"", "[]", "false"),
                        "El certificado es obligatorio"),
                Arguments.of(cuerpo(lectura, "\"" + "C".repeat(81) + "\"", "null", "\"2027-01-31\"", "[]", "false"),
                        "El certificado no puede pasar de 80 caracteres"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "\"" + "E".repeat(121) + "\"", "\"2027-01-31\"", "[]",
                        "false"), "La empresa calibradora no puede pasar de 120 caracteres"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "null", "null", "[]", "false"),
                        "El vencimiento del certificado es obligatorio"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "null", "\"2027-01-31\"", "null", "false"),
                        "La lista de incertidumbres es obligatoria, aunque esté vacía"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "null", "\"2027-01-31\"", "[" + cincuentaYUna + "]", "false"),
                        "Un certificado declara como mucho 50 incertidumbres"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "null", "\"2027-01-31\"", "[]", "null"),
                        "Hay que decir si se comparó la serie"),
                Arguments.of(cuerpo(lectura, "\"C-1\"", "null", "\"2027-01-31\"", "[" + u("null") + "]", "false"),
                        "La incertidumbre necesita su unidad"));
    }

    @ParameterizedTest(name = "«{1}»")
    @MethodSource("invalidos")
    void seRechazaConSuMensaje(String cuerpo, String mensaje) throws Exception {
        mockMvc.perform(post("/v1/api/reference-standards/" + UUID.randomUUID() + "/certificates")
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details", Matchers.hasItem(mensaje)));
    }
}
