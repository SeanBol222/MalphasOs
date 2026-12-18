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

    private static final List<String> CUATRO_TELEFONOS = List.of("6011111111", "6012222222", "6013333333", "6014444444");

    @Test
    @DisplayName("de cuatro telefonos congelados se muestran los dos primeros, y los cuatro siguen en el documento (V76)")
    void dosTelefonosVisiblesDeCuatro() {
        ReportDocument.Cliente cliente = new ReportDocument.Cliente("Clínica", "900", "Norte", "Calle 1", "Ciudad",
                "Urgencias", List.of(), CUATRO_TELEFONOS, List.of());

        assertThat(cliente.telefonosVisibles()).containsExactly("6011111111", "6012222222");
        assertThat(cliente.telefonos()).isEqualTo(CUATRO_TELEFONOS);
    }

    @Test
    @DisplayName("sin telefonos, o con la lista nula de un documento viejo, no se muestra ninguno (V76)")
    void sinTelefonos() {
        assertThat(new ReportDocument.Cliente("C", "9", "N", "D", "Ci", "A", List.of(), null, List.of())
                .telefonosVisibles()).isEmpty();
    }

    @Test
    @DisplayName("los telefonos que se muestran no viajan en el JSON del documento: se guardan los cuatro (V76)")
    void telefonosIdaYVueltaPorJson() {
        JsonMapper json = JsonMapper.builder().build();
        ReportDocument.Cliente cliente = new ReportDocument.Cliente("Clínica", "900", "Norte", "Calle 1", "Ciudad",
                "Urgencias", List.of(), CUATRO_TELEFONOS, List.of());

        String escrito = json.writeValueAsString(cliente);

        assertThat(escrito).doesNotContain("telefonosVisibles");
        assertThat(json.readValue(escrito, ReportDocument.Cliente.class).telefonos()).isEqualTo(CUATRO_TELEFONOS);
    }
}
