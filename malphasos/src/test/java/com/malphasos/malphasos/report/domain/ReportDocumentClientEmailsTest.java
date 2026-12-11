package com.malphasos.malphasos.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Los correos del cliente en un informe (V72, 2026-12-11): se muestran como mucho dos, y lo congelado se guarda
 * entero. Un informe cerrado antes de V72 puede llevar diez, y no se reescribe.
 */
class ReportDocumentClientEmailsTest {

    private static final List<String> DIEZ =
            IntStream.rangeClosed(1, 10).mapToObj(i -> "correo" + i + "@clinica.co").toList();

    private static ReportDocument.Cliente conCorreos(List<String> correos) {
        return new ReportDocument.Cliente("Clínica", "900", "Norte", "Calle 1", "Ciudad", "Urgencias",
                List.of(), List.of(), correos);
    }

    @Test
    @DisplayName("de diez congelados se muestran los dos primeros, y los diez siguen en el documento")
    void dosVisiblesDeDiez() {
        ReportDocument.Cliente cliente = conCorreos(DIEZ);

        assertThat(cliente.correosVisibles()).containsExactly("correo1@clinica.co", "correo2@clinica.co");
        assertThat(cliente.correos()).isEqualTo(DIEZ);
    }

    @Test
    @DisplayName("sin correos, o con la lista nula de un documento viejo, no se muestra ninguno")
    void sinCorreos() {
        assertThat(conCorreos(List.of()).correosVisibles()).isEmpty();
        assertThat(conCorreos(null).correosVisibles()).isEmpty();
    }

    @Test
    @DisplayName("lo que se muestra no viaja en el JSON del documento: leerlo y escribirlo deja los diez")
    void idaYVueltaPorJson() {
        JsonMapper json = JsonMapper.builder().build();

        String escrito = json.writeValueAsString(conCorreos(DIEZ));
        ReportDocument.Cliente leido = json.readValue(escrito, ReportDocument.Cliente.class);

        assertThat(escrito).doesNotContain("correosVisibles");
        assertThat(leido.correos()).isEqualTo(DIEZ);
        assertThat(json.writeValueAsString(leido)).isEqualTo(escrito);
    }
}
