package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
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
        // Dos unidades de temperatura: desde V75 la unidad de un parámetro es de una magnitud de su familia.
        List<UUID> unidades = jdbcTemplate.queryForList("SELECT u.k_id_unidad_medida FROM unidad_medida u"
                + " JOIN magnitud m ON m.k_id_magnitud = u.k_id_magnitud"
                + " WHERE m.n_codigo_magnitud = 'temperatura' AND u.b_estado_activo"
                + " ORDER BY u.n_simbolo_unidad LIMIT 2", UUID.class);
        gramo = unidades.get(0);
        kilo = unidades.get(1);
    }

    /** Una calibración de termometría con esos parámetros, asociada al tipo. */
    private CalibrationTemplateDetail crear(ParameterDraft... parametros) {
        CalibrationTemplateDetail creada = plantillas.create(new CreateCalibrationTemplateCommand(
                "Calibración " + System.nanoTime(), CalibrationFamily.TERMOMETRIA, "Método", List.of(parametros)));

        return plantillas.assignTypes(new AssignCalibrationTemplateTypesCommand(
                creada.plantilla().getId(), List.of(tipo)));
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
        CalibrationTemplateDetail creada = crear(parametro(null, "Masa", gramo), parametro(null, "Volumen", gramo));
        UUID id = creada.plantilla().getId();
        String nombre = creada.plantilla().getNombre();
        List<CalibrationParameter> declarados = creada.plantilla().getParametros();
        CalibrationParameter masa = declarados.get(0);
        CalibrationParameter volumen = declarados.get(1);
        patrones.assign(new AssignCalibrationParameterStandardsCommand(id, masa.id(), List.of(unPatron())));
        patrones.assign(new AssignCalibrationParameterStandardsCommand(id, volumen.id(), List.of(unPatron())));

        plantillas.declare(new DeclareCalibrationTemplateCommand(id, nombre, "Método",
                List.of(parametro(masa.id(), "Masa", kilo), parametro(volumen.id(), "Volumen", gramo))));

        assertThat(admitidos(masa.id())).isZero();
        assertThat(admitidos(volumen.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("declarar de nuevo con la misma unidad conserva los patrones")
    void mismaUnidad() {
        CalibrationTemplateDetail creada = crear(parametro(null, "Masa", gramo));
        CalibrationParameter masa = creada.plantilla().getParametros().getFirst();
        patrones.assign(new AssignCalibrationParameterStandardsCommand(
                creada.plantilla().getId(), masa.id(), List.of(unPatron())));

        plantillas.declare(new DeclareCalibrationTemplateCommand(creada.plantilla().getId(),
                creada.plantilla().getNombre(), "Otro método", List.of(parametro(masa.id(), "Masa en balanza", gramo))));

        assertThat(admitidos(masa.id())).isEqualTo(1);
    }
}
