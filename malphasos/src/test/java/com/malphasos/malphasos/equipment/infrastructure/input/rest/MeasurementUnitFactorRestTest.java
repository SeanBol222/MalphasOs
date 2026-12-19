package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Las unidades de una magnitud dicen su factor de conversión (V78), sin ceros de más; sin factor, nulo. Solo lee. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeasurementUnitFactorRestTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID magnitud(String codigo) {
        return jdbc.queryForObject("SELECT k_id_magnitud FROM magnitud WHERE n_codigo_magnitud = ?", UUID.class,
                codigo);
    }

    @Test
    @DisplayName("las unidades de masa traen 0.001, 1 y 1000")
    void masa() throws Exception {
        mockMvc.perform(get("/v1/api/magnitudes/" + magnitud("masa") + "/units"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.simbolo == 'mg')].factorConversion").value(Matchers.contains(0.001)))
                .andExpect(jsonPath("$[?(@.simbolo == 'g')].factorConversion").value(Matchers.contains(1)))
                .andExpect(jsonPath("$[?(@.simbolo == 'kg')].factorConversion").value(Matchers.contains(1000)));
    }

    @Test
    @DisplayName("las de temperatura no se convierten: factor nulo")
    void temperatura() throws Exception {
        mockMvc.perform(get("/v1/api/magnitudes/" + magnitud("temperatura") + "/units"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.simbolo == '°C')].factorConversion").value(
                        Matchers.contains(Matchers.nullValue())));
    }
}
