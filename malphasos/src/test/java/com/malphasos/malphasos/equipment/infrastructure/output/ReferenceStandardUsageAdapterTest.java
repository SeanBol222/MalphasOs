package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.time.LocalDate;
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
 * En qué unidades se usa un patrón (V78), contra PostgreSQL real con el catálogo de V10: sus verificaciones vigentes y
 * los parámetros de calibración vigentes que lo admiten; lo retirado y lo de otro patrón no cuentan. Se deshace al
 * terminar.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ReferenceStandardUsageAdapterTest {

    @Autowired private ReferenceStandardUsageAdapter uso;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private UUID otroPatron;
    private UUID tipo;

    private UUID unidad(String magnitud, String simbolo) {
        return jdbc.queryForObject("SELECT u.k_id_unidad_medida FROM unidad_medida u JOIN magnitud m USING"
                + " (k_id_magnitud) WHERE m.n_codigo_magnitud = ? AND u.n_simbolo_unidad = ?", UUID.class, magnitud,
                simbolo);
    }

    private UUID nuevoPatron() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                + " f_vencimiento_certificado, b_estado_activo) VALUES (?, 'Pesas', ?, 'C-1', ?, true)",
                id, "USO-" + System.nanoTime(), LocalDate.of(2027, 1, 31));
        return id;
    }

    private UUID nuevoTipo(boolean activo) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                + " t_recomendaciones_cuidado, t_tecnologia_predominante, b_estado_activo)"
                + " VALUES (?, ?, 'D', 'C', 'T', ?)", id, "Tipo " + System.nanoTime(), activo);
        return id;
    }

    private void verificacion(UUID deTipo, UUID unidad, boolean activa, UUID conPatron) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO verificacion_tipo_equipo (k_id_verificacion, k_id_tipo_equipo, k_id_unidad_medida,"
                + " n_modalidad_verificacion, b_estado_activo) VALUES (?, ?, ?, 'patron_equipo_variable', ?)",
                id, deTipo, unidad, activa);
        jdbc.update("INSERT INTO patron_verificacion (k_id_verificacion, k_id_equipo_patron) VALUES (?, ?)", id,
                conPatron);
    }

    private void parametro(UUID unidad, boolean activo, boolean calibracionActiva, UUID conPatron) {
        UUID calibracion = UUID.randomUUID();
        jdbc.update("INSERT INTO plantilla_calibracion (k_id_plantilla_calibracion, n_nombre, n_familia,"
                + " t_metodo_calibracion, b_estado_activo) VALUES (?, ?, 'BALANZAS', 'Método', ?)",
                calibracion, "Calibración " + System.nanoTime(), calibracionActiva);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO parametro_calibracion (k_id_parametro_calibracion, k_id_plantilla_calibracion,"
                + " n_nombre, k_id_unidad_medida, i_orden, b_estado_activo) VALUES (?, ?, 'Masa', ?, 1, ?)",
                id, calibracion, unidad, activo);
        jdbc.update("INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)"
                + " VALUES (?, ?)", id, conPatron);
    }

    @BeforeEach
    void dosPatrones() {
        patron = nuevoPatron();
        otroPatron = nuevoPatron();
        tipo = nuevoTipo(true);
    }

    @Test
    @DisplayName("las unidades de sus verificaciones vigentes y de los parámetros vigentes que lo admiten")
    void lasQueUsa() {
        verificacion(tipo, unidad("masa", "g"), true, patron);
        parametro(unidad("masa", "kg"), true, true, patron);

        assertThat(uso.unitsInUse(patron)).containsExactlyInAnyOrder(unidad("masa", "g"), unidad("masa", "kg"));
    }

    @Test
    @DisplayName("lo retirado no cuenta: la verificación, su tipo, el parámetro o su calibración")
    void loRetiradoNo() {
        verificacion(tipo, unidad("masa", "mg"), false, patron);
        verificacion(nuevoTipo(false), unidad("volumen", "mL"), true, patron);
        parametro(unidad("masa", "kg"), false, true, patron);
        parametro(unidad("presion", "kPa"), true, false, patron);

        assertThat(uso.unitsInUse(patron)).isEmpty();
    }

    @Test
    @DisplayName("lo de otro patrón no cuenta, y una unidad usada dos veces sale una vez")
    void loDeOtroNo() {
        verificacion(tipo, unidad("masa", "g"), true, otroPatron);
        verificacion(tipo, unidad("masa", "kg"), true, patron);
        parametro(unidad("masa", "kg"), true, true, patron);

        assertThat(uso.unitsInUse(patron)).containsExactly(unidad("masa", "kg"));
    }
}
