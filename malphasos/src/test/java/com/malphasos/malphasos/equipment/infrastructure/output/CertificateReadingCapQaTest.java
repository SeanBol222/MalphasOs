package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * El tope por hora cuenta solo las lecturas que fueron a la IA (QA, V77, R13): subir un PDF sin leer no cuesta y no
 * gasta el tope. Contra PostgreSQL real; se mide la diferencia, porque otras clases pueden dejar lecturas de la última
 * hora. Datos inventados; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateReadingCapQaTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CertificateReadingPort lecturas;

    private UUID patron;
    private String huella;

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
    }

    @Test
    @DisplayName("tres subidas sin leer no cuentan para el tope; dos lecturas con modelo, sí, y en la ventana de la hora")
    void soloCuentanLasLecturas() throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo tope", "serie": "TOPE-%d", "certificado": "CAL-1",
                                 "vencimientoCertificado": "2027-03-31"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        byte[] pdf = PdfDePrueba.conPaginas(1, "tope-por-hora");
        huella = CertificateFile.huellaDe(pdf);
        Instant hace = Instant.now().minus(Duration.ofHours(1));
        long antes = lecturas.lockAndCountReadSince(hace);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                            .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                            .param("leer", "false"))
                    .andExpect(status().isCreated());
        }
        assertThat(lecturas.lockAndCountReadSince(hace)).isEqualTo(antes);

        lecturas.save(CertificateReading.reading(patron, huella, "modelo-de-ejemplo", Instant.now(), null));
        lecturas.save(CertificateReading.reading(patron, huella, "modelo-de-ejemplo", Instant.now(), null));
        // Una de hace dos horas ya salió de la ventana.
        lecturas.save(CertificateReading.reading(patron, huella, "modelo-de-ejemplo",
                Instant.now().minus(Duration.ofHours(2)), null));

        assertThat(lecturas.lockAndCountReadSince(hace)).isEqualTo(antes + 2);
    }
}
