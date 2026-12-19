package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * V78, el factor de cada unidad a la unidad base de su magnitud (2026-12-19), contra un PostgreSQL real con el catálogo
 * que siembra V10: cada factor sembrado, lo que queda sin factor y lo que la restricción rechaza. Todo se deshace al
 * terminar.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class UnitConversionFactorSchemaTest {

    /** La lista del diseño, por magnitud y símbolo. */
    private static final Map<String, String> SEMBRADOS = Map.ofEntries(
            Map.entry("masa|mg", "0.001"), Map.entry("masa|g", "1"), Map.entry("masa|kg", "1000"),
            Map.entry("volumen|µL", "0.001"), Map.entry("volumen|mL", "1"), Map.entry("volumen|L", "1000"),
            Map.entry("longitud|mm", "1"), Map.entry("longitud|cm", "10"), Map.entry("longitud|m", "1000"),
            Map.entry("tiempo|s", "1"), Map.entry("tiempo|min", "60"), Map.entry("tiempo|h", "3600"),
            Map.entry("corriente_electrica|µA", "0.001"), Map.entry("corriente_electrica|mA", "1"),
            Map.entry("corriente_electrica|A", "1000"),
            Map.entry("tension_electrica|mV", "1"), Map.entry("tension_electrica|V", "1000"),
            Map.entry("resistencia_electrica|Ω", "1"), Map.entry("resistencia_electrica|kΩ", "1000"),
            Map.entry("potencia|W", "1"), Map.entry("potencia|kW", "1000"),
            Map.entry("flujo|mL/h", "1"), Map.entry("flujo|mL/min", "60"), Map.entry("flujo|L/min", "60000"),
            Map.entry("presion|kPa", "1000"), Map.entry("presion|bar", "100000"),
            Map.entry("presion|mmHg", "133.322387415"), Map.entry("presion|psi", "6894.757293168"),
            Map.entry("presion|cmH2O", "98.0665"),
            Map.entry("humedad_relativa|%", "1"), Map.entry("humedad_relativa|%HR", "1"));

    @Autowired private JdbcTemplate jdbcTemplate;

    private List<Map<String, Object>> unidadesSembradas() {
        return jdbcTemplate.queryForList("""
                SELECT m.n_codigo_magnitud AS magnitud, u.n_simbolo_unidad AS simbolo, u.d_factor_conversion AS factor
                  FROM unidad_medida u JOIN magnitud m USING (k_id_magnitud)
                """);
    }

    @Test
    @DisplayName("cada factor sembrado es el de la lista del diseño, exacto")
    void cadaFactorSembrado() {
        Map<String, BigDecimal> enLaBase = new java.util.HashMap<>();
        for (Map<String, Object> fila : unidadesSembradas()) {
            enLaBase.put(fila.get("magnitud") + "|" + fila.get("simbolo"), (BigDecimal) fila.get("factor"));
        }

        SEMBRADOS.forEach((unidad, factor) -> assertThat(enLaBase.get(unidad)).as(unidad)
                .isNotNull()
                .isEqualByComparingTo(factor));
    }

    @Test
    @DisplayName("una unidad fuera de la lista queda sin factor: °C, °F, K, latidos, concentración")
    void fueraDeLaListaSinFactor() {
        List<String> conFactorFuera = unidadesSembradas().stream()
                .filter(fila -> fila.get("factor") != null)
                .map(fila -> fila.get("magnitud") + "|" + fila.get("simbolo"))
                .filter(unidad -> !SEMBRADOS.containsKey(unidad))
                .toList();

        assertThat(conFactorFuera).isEmpty();
        for (String unidad : List.of("temperatura|°C", "temperatura|°F", "temperatura|K", "frecuencia|lpm",
                "concentracion|%", "concentracion|ppm", "concentracion|mg/L")) {
            assertThat(unidadesSembradas()).as(unidad)
                    .anySatisfy(fila -> {
                        assertThat(fila.get("magnitud") + "|" + fila.get("simbolo")).isEqualTo(unidad);
                        assertThat(fila.get("factor")).isNull();
                    });
        }
    }

    private void ponerFactor(String factor) {
        jdbcTemplate.update("UPDATE unidad_medida SET d_factor_conversion = CAST(? AS numeric)"
                + " WHERE n_simbolo_unidad = 'J'", factor);
    }

    @Test
    @DisplayName("un factor cero no entra")
    void ceroNo() {
        assertThatThrownBy(() -> ponerFactor("0"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_unidad_medida_factor_conversion");
    }

    @Test
    @DisplayName("un factor negativo no entra")
    void negativoNo() {
        assertThatThrownBy(() -> ponerFactor("-1"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_unidad_medida_factor_conversion");
    }

    @Test
    @DisplayName("un factor positivo, o ninguno, sí")
    void positivoONulo() {
        ponerFactor("0.000000000001");
        jdbcTemplate.update("UPDATE unidad_medida SET d_factor_conversion = NULL WHERE n_simbolo_unidad = 'J'");

        assertThat(jdbcTemplate.queryForObject("SELECT d_factor_conversion FROM unidad_medida"
                + " WHERE n_simbolo_unidad = 'J'", BigDecimal.class)).isNull();
    }
}
