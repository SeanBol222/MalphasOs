package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Los patrones de cada parámetro de calibración contra PostgreSQL real (V70): ida y vuelta y reemplazo. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationParameterStandardsPersistenceTest {

    @Autowired private CalibrationParameterStandardsPersistenceAdapter adapter;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID parametro;
    private UUID otroParametro;

    @BeforeEach
    void dosParametros() {
        UUID calibracion = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO plantilla_calibracion (k_id_plantilla_calibracion, n_nombre, n_familia,"
                        + " t_metodo_calibracion) VALUES (?, ?, 'TERMOMETRIA', 'M')",
                calibracion, "Calibración " + System.nanoTime());
        UUID unidad = jdbcTemplate.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 1", UUID.class);
        parametro = unParametro(calibracion, unidad, "Masa", 1);
        otroParametro = unParametro(calibracion, unidad, "Volumen", 2);
    }

    private UUID unParametro(UUID calibracion, UUID unidad, String nombre, int orden) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO parametro_calibracion (k_id_parametro_calibracion, k_id_plantilla_calibracion, n_nombre,"
                        + " k_id_unidad_medida, i_orden) VALUES (?, ?, ?, ?, ?)", id, calibracion, nombre, unidad, orden);

        return id;
    }

    private UUID unPatron() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                        + " f_vencimiento_certificado) VALUES (?, 'Patrón', ?, 'C-1', ?)",
                id, "S-" + System.nanoTime(), LocalDate.of(2030, 1, 1));

        return id;
    }

    private CalibrationParameterStandards asignar(UUID deParametro, UUID... patrones) {
        CalibrationParameterStandards guardados = adapter.findByParameter(deParametro);
        guardados.assign(List.of(patrones));

        return adapter.save(guardados);
    }

    @Test
    @DisplayName("un parámetro sin patrones se lee vacío, y se pide uno por parámetro en el orden pedido")
    void vacio() {
        assertThat(adapter.findByParameter(parametro).getPatrones()).isEmpty();
        assertThat(adapter.findByParameters(List.of(otroParametro, parametro)))
                .extracting(CalibrationParameterStandards::getIdParametro)
                .containsExactly(otroParametro, parametro);
        assertThat(adapter.findByParameters(List.of())).isEmpty();
    }

    @Test
    @DisplayName("ida y vuelta, sin mezclar los de un parámetro con los de otro")
    void idaYVuelta() {
        UUID a = unPatron();
        UUID b = unPatron();
        asignar(parametro, a, b);
        asignar(otroParametro, b);

        assertThat(adapter.findByParameter(parametro).getPatrones()).containsExactlyInAnyOrder(a, b);
        assertThat(adapter.findByParameter(otroParametro).getPatrones()).containsExactly(b);
    }

    @Test
    @DisplayName("guardar de nuevo reemplaza el conjunto: lo que no va, sale; lo nuevo, entra")
    void reemplazo() {
        UUID a = unPatron();
        UUID b = unPatron();
        UUID c = unPatron();
        asignar(parametro, a, b);

        asignar(parametro, b, c);

        assertThat(adapter.findByParameter(parametro).getPatrones()).containsExactlyInAnyOrder(b, c);
    }

    @Test
    @DisplayName("una lista vacía los quita todos, y solo los de ese parámetro")
    void vaciar() {
        UUID a = unPatron();
        asignar(parametro, a);
        asignar(otroParametro, a);

        asignar(parametro);

        assertThat(adapter.findByParameter(parametro).getPatrones()).isEmpty();
        assertThat(adapter.findByParameter(otroParametro).getPatrones()).containsExactly(a);
    }
}
