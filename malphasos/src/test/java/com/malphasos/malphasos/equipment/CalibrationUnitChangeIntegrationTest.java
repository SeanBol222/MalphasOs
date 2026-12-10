package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import java.math.BigDecimal;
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

/**
 * Un parámetro que cambia de unidad pierde los patrones admitidos (V70), de punta a punta: el servicio de la
 * plantilla, el de los patrones y la base real. La regla la pone el servicio y no el almacén, y esta prueba es
 * la que lo demuestra con las filas a la vista.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationUnitChangeIntegrationTest {

    @Autowired private CalibrationTemplateServicePort plantillas;
    @Autowired private CalibrationParameterStandardsServicePort patrones;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID tipo;
    private UUID gramo;
    private UUID kilo;

    @BeforeEach
    void unTipo() {
        tipo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                        + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'D', 'C', 'T')",
                tipo, "Tipo " + System.nanoTime());
        List<UUID> unidades = jdbcTemplate.queryForList("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 2", UUID.class);
        gramo = unidades.get(0);
        kilo = unidades.get(1);
    }

    private ParameterDraft parametro(UUID id, String nombre, UUID unidad) {
        return new ParameterDraft(id, nombre, unidad, false, List.of(new TestDraft(CalibrationShape.EXACTITUD, 1, null,
                List.of(new PointDraft(new BigDecimal("1"), null, new BigDecimal("1"), false)))));
    }

    private UUID unPatron() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                        + " f_vencimiento_certificado) VALUES (?, 'Patrón', ?, 'C-1', ?)",
                id, "S-" + System.nanoTime(), LocalDate.of(2030, 1, 1));

        return id;
    }

    private int admitidos(UUID parametro) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM patron_parametro_calibracion WHERE k_id_parametro_calibracion = ?",
                Integer.class, parametro);
    }

    @Test
    @DisplayName("cambiar la unidad vacía los patrones de ese parámetro y deja los de los demás")
    void cambiarLaUnidad() {
        List<CalibrationParameter> declarados = plantillas.declare(new DeclareCalibrationTemplateCommand(
                tipo, "Método", List.of(parametro(null, "Masa", gramo), parametro(null, "Volumen", gramo))))
                .getParametros();
        CalibrationParameter masa = declarados.get(0);
        CalibrationParameter volumen = declarados.get(1);
        patrones.assign(new AssignCalibrationParameterStandardsCommand(tipo, masa.id(), List.of(unPatron())));
        patrones.assign(new AssignCalibrationParameterStandardsCommand(tipo, volumen.id(), List.of(unPatron())));

        plantillas.declare(new DeclareCalibrationTemplateCommand(
                tipo, "Método", List.of(parametro(masa.id(), "Masa", kilo), parametro(volumen.id(), "Volumen", gramo))));

        assertThat(admitidos(masa.id())).isZero();
        assertThat(admitidos(volumen.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("declarar de nuevo con la misma unidad conserva los patrones")
    void mismaUnidad() {
        CalibrationParameter masa = plantillas.declare(new DeclareCalibrationTemplateCommand(
                tipo, "Método", List.of(parametro(null, "Masa", gramo)))).getParametros().getFirst();
        patrones.assign(new AssignCalibrationParameterStandardsCommand(tipo, masa.id(), List.of(unPatron())));

        plantillas.declare(new DeclareCalibrationTemplateCommand(
                tipo, "Otro método", List.of(parametro(masa.id(), "Masa en balanza", gramo))));

        assertThat(admitidos(masa.id())).isEqualTo(1);
    }
}
