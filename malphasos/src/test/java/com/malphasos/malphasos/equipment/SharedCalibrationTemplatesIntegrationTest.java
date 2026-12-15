package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateTypeInOpenReportsException;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
 * Las calibraciones compartidas (V75) de punta a punta: el servicio con sus adaptadores reales —el de la
 * persistencia y el de los borradores, que vive en {@code report}— contra PostgreSQL. Las pruebas del servicio usan
 * dobles; aquí se ve que la regla de los borradores con datos (E6) lee los reportes de verdad, que mover un tipo deja
 * una sola fila en la asociación, que el nombre se compara en la base sin mayúsculas ni espacios, y que las
 * magnitudes de cada familia son los códigos que la base sembró.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class SharedCalibrationTemplatesIntegrationTest {

    private static final String CON_DATOS = """
            {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [],
             "calibracion": {"parametros": [{"idParametro": "%s", "puntos": []}]}}
            """.formatted(UUID.randomUUID());
    private static final String SECCION_VACIA = """
            {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [], "calibracion": {"parametros": []}}
            """;

    @Autowired private CalibrationTemplateServicePort calibraciones;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID kilo;
    private UUID celsius;
    private UUID humedad;
    private UUID area;
    private UUID sede;
    private UUID fabricante;
    private int equipos;

    @BeforeEach
    void unCliente() {
        kilo = unidad("masa", "kg");
        celsius = unidad("temperatura", "°C");
        humedad = unidad("humedad_relativa", "%HR");

        fabricante = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, "Fabricante " + System.nanoTime());
        // Su propio país y su propia ciudad: otras clases vacían ciudad, y la sembrada no está siempre.
        UUID pais = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + System.nanoTime());
        UUID ciudad = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + System.nanoTime(), pais);
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)"
                + " VALUES (?, ?, 'NIT_juridico', ?)", cliente,
                String.valueOf(1_000_000_000L + System.nanoTime() % 9_000_000_000L), "Hospital " + System.nanoTime());
        sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente,"
                + " k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Urgencias', ?)", area, sede);
    }

    private UUID unidad(String magnitud, String simbolo) {
        return jdbcTemplate.queryForObject("SELECT u.k_id_unidad_medida FROM unidad_medida u"
                + " JOIN magnitud m ON m.k_id_magnitud = u.k_id_magnitud"
                + " WHERE m.n_codigo_magnitud = ? AND u.n_simbolo_unidad = ?", UUID.class, magnitud, simbolo);
    }

    private UUID unTipo() {
        UUID tipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'd', 'r', 'ELECTRONICA')",
                tipo, "Tipo " + System.nanoTime());
        return tipo;
    }

    /** Un borrador de una orden de calibración, de un equipo nuevo de ese tipo, con ese contenido. */
    private void unBorradorDe(UUID tipo, String contenido) {
        equipos++;
        UUID marca = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca,
                "Marca " + System.nanoTime() + "-" + equipos);
        UUID equipo = UUID.randomUUID();
        UUID modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                equipo, tipo, marca);
        jdbcTemplate.update("INSERT INTO modelo (k_id_modelo, k_id_fabricante, k_id_equipo, n_nombre_modelo)"
                + " VALUES (?, ?, ?, ?)", modelo, fabricante, equipo, "Modelo " + System.nanoTime());
        UUID delCliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio) VALUES (?, ?, ?, ?)", delCliente, "SN-" + System.nanoTime() + "-" + equipos,
                modelo, area);
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion) VALUES (?, ?, DATE '2026-12-10', 'ANUAL',"
                + " 'CALIBRACION', 'EN_EJECUCION')", orden, sede);
        jdbcTemplate.update("INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_contenido, b_estado_activo)"
                + " VALUES (?, ?, ?, 'BORRADOR', ?::jsonb, true)", UUID.randomUUID(), orden, delCliente, contenido);
    }

    private static List<TestDraft> exactitud() {
        return List.of(new TestDraft(CalibrationShape.EXACTITUD, 1, null,
                List.of(new PointDraft(new BigDecimal("10"), null, new BigDecimal("0.5"), false))));
    }

    private CalibrationTemplateDetail unaBalanza(String nombre) {
        return calibraciones.create(new CreateCalibrationTemplateCommand(nombre, CalibrationFamily.BALANZAS, "Método",
                List.of(new ParameterDraft(null, "Masa", kilo, true, exactitud()))));
    }

    private CalibrationTemplateDetail asociar(UUID calibracion, UUID... tipos) {
        return calibraciones.assignTypes(new AssignCalibrationTemplateTypesCommand(calibracion, List.of(tipos)));
    }

    private int filasDeAsociacion(UUID tipo) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM tipo_equipo_calibracion WHERE k_id_tipo_equipo = ?",
                Integer.class, tipo);
    }

    private static String unico(String base) {
        return base + " " + System.nanoTime();
    }

    @Test
    @DisplayName("mover un tipo de una calibración a otra lo saca de la primera, deja una sola fila y el tipo lee la"
            + " nueva (regla 1, E5)")
    void moverUnTipo() {
        UUID tipo = unTipo();
        UUID primera = unaBalanza(unico("Bascula de piso")).plantilla().getId();
        UUID segunda = unaBalanza(unico("Bascula de mesa")).plantilla().getId();
        asociar(primera, tipo);

        CalibrationTemplateDetail movida = asociar(segunda, tipo);

        assertThat(movida.tipos()).extracting(CalibrationTemplateDetail.TypeRef::id).containsExactly(tipo);
        assertThat(calibraciones.get(primera).plantilla().getTipos()).isEmpty();
        assertThat(calibraciones.get(primera).plantilla().isEstadoActivo()).isTrue();
        assertThat(calibraciones.templateOf(tipo).getId()).isEqualTo(segunda);
        assertThat(filasDeAsociacion(tipo)).isEqualTo(1);
        assertThat(calibraciones.typesForAssignment()).filteredOn(t -> t.id().equals(tipo))
                .extracting(t -> t.calibracion().id()).containsExactly(segunda);
    }

    @Test
    @DisplayName("un borrador con datos de calibración bloquea mover, quitar y retirar con 409, y nada cambia en la"
            + " base (regla 2, E6)")
    void unBorradorConDatosBloquea() {
        UUID tipo = unTipo();
        UUID primera = unaBalanza(unico("Gramera")).plantilla().getId();
        UUID segunda = unaBalanza(unico("Gramera fina")).plantilla().getId();
        asociar(primera, tipo);
        unBorradorDe(tipo, CON_DATOS);

        assertThatThrownBy(() -> asociar(segunda, tipo))
                .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class)
                .hasMessageContaining("1 reporte abierto");
        assertThatThrownBy(() -> asociar(primera))
                .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class);
        assertThatThrownBy(() -> calibraciones.retire(new RetireCalibrationTemplateCommand(primera)))
                .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class);

        assertThat(calibraciones.templateOf(tipo).getId()).isEqualTo(primera);
        assertThat(calibraciones.get(primera).plantilla().isEstadoActivo()).isTrue();
        assertThat(calibraciones.typesForAssignment()).filteredOn(t -> t.id().equals(tipo))
                .extracting(EquipmentTypeForCalibration::borradoresAbiertos).containsExactly(1);
    }

    @Test
    @DisplayName("un tipo con borradores con datos tampoco entra en una calibración, aunque no estuviera en ninguna")
    void unBorradorConDatosNoEntra() {
        UUID tipo = unTipo();
        UUID calibracion = unaBalanza(unico("Bascula colgante")).plantilla().getId();
        unBorradorDe(tipo, CON_DATOS);
        unBorradorDe(tipo, CON_DATOS);

        assertThatThrownBy(() -> asociar(calibracion, tipo))
                .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class)
                .hasMessageContaining("2 reportes abiertos");
        assertThat(filasDeAsociacion(tipo)).isZero();
    }

    @Test
    @DisplayName("con borradores sin datos —la sección vacía— se mueve y se retira, y el tipo queda sin calibrar"
            + " (regla 2, E7)")
    void unBorradorSinDatosNoBloquea() {
        UUID tipo = unTipo();
        UUID primera = unaBalanza(unico("Balanza analitica")).plantilla().getId();
        UUID segunda = unaBalanza(unico("Balanza de precision")).plantilla().getId();
        asociar(primera, tipo);
        unBorradorDe(tipo, SECCION_VACIA);

        asociar(segunda, tipo);
        calibraciones.retire(new RetireCalibrationTemplateCommand(segunda));

        CalibrationTemplate delTipo = calibraciones.templateOf(tipo);
        assertThat(delTipo.getId()).isNull();
        assertThat(delTipo.declarada()).isFalse();
        assertThat(filasDeAsociacion(tipo)).isZero();
        CalibrationTemplateDetail retirada = calibraciones.get(segunda);
        assertThat(retirada.plantilla().isEstadoActivo()).isFalse();
        assertThat(retirada.plantilla().getParametros()).hasSize(1);
        assertThat(calibraciones.typesForAssignment()).filteredOn(t -> t.id().equals(tipo))
                .extracting(EquipmentTypeForCalibration::calibracion).containsOnlyNulls();
    }

    @Test
    @DisplayName("el nombre se compara en la base sin mayúsculas ni espacios de los bordes, y una retirada lo deja"
            + " libre (regla 3)")
    void nombreUnico() {
        String nombre = unico("Bascula Neonatal");
        UUID primera = unaBalanza(nombre).plantilla().getId();

        assertThatThrownBy(() -> unaBalanza("  " + nombre.toUpperCase() + "  "))
                .isInstanceOf(CalibrationTemplateNameTakenException.class);
        assertThatThrownBy(() -> calibraciones.copy(new CopyCalibrationTemplateCommand(primera, nombre.toLowerCase())))
                .isInstanceOf(CalibrationTemplateNameTakenException.class);

        calibraciones.retire(new RetireCalibrationTemplateCommand(primera));

        CalibrationTemplateDetail otra = unaBalanza(" " + nombre.toLowerCase() + " ");
        assertThat(otra.plantilla().getNombre()).isEqualTo(nombre.toLowerCase());
        assertThat(otra.plantilla().getId()).isNotEqualTo(primera);
    }

    @Test
    @DisplayName("las magnitudes de cada familia son los códigos sembrados: kg en balanzas, °C y %HR en termometría,"
            + " y al revés no (regla 4)")
    void magnitudesSembradas() {
        CalibrationTemplateDetail termohigrometro = calibraciones.create(new CreateCalibrationTemplateCommand(
                unico("Termohigrometro"), CalibrationFamily.TERMOMETRIA, "Método",
                List.of(new ParameterDraft(null, "Temperatura", celsius, false, exactitud()),
                        new ParameterDraft(null, "Humedad relativa", humedad, false, exactitud()))));

        assertThat(termohigrometro.plantilla().getParametros()).hasSize(2);
        assertThatThrownBy(() -> calibraciones.create(new CreateCalibrationTemplateCommand(unico("Balanza en grados"),
                CalibrationFamily.BALANZAS, "Método",
                List.of(new ParameterDraft(null, "Masa", celsius, true, exactitud())))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("°C");
        assertThatThrownBy(() -> calibraciones.create(new CreateCalibrationTemplateCommand(unico("Termometro en kilos"),
                CalibrationFamily.TERMOMETRIA, "Método",
                List.of(new ParameterDraft(null, "Temperatura", kilo, false, exactitud())))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("kg");
    }

    @Test
    @DisplayName("la copia guardada no comparte ningún identificador con el original, ni lo toca, y nace sin tipos"
            + " (regla 8)")
    void copiaSinIdentificadoresCompartidos() {
        UUID tipo = unTipo();
        CalibrationTemplateDetail original = calibraciones.create(new CreateCalibrationTemplateCommand(
                unico("Bascula de piso"), CalibrationFamily.BALANZAS, "Método",
                List.of(new ParameterDraft(null, "Masa", kilo, true, List.of(
                        new TestDraft(CalibrationShape.EXACTITUD, 1, null, List.of(
                                new PointDraft(new BigDecimal("40"), null, new BigDecimal("0.1"), false),
                                new PointDraft(new BigDecimal("120"), null, new BigDecimal("0.2"), false))),
                        new TestDraft(CalibrationShape.POSICIONES, 1, new BigDecimal("40"), List.of(
                                new PointDraft(null, "Centro", new BigDecimal("0.1"), false),
                                new PointDraft(null, "Atras", new BigDecimal("0.1"), false))),
                        new TestDraft(CalibrationShape.REPETIBILIDAD, 10, null, List.of(
                                new PointDraft(new BigDecimal("60"), null, new BigDecimal("0.1"), false))))))));
        asociar(original.plantilla().getId(), tipo);

        CalibrationTemplateDetail copia = calibraciones.copy(
                new CopyCalibrationTemplateCommand(original.plantilla().getId(), unico("Bascula de piso (copia)")));

        CalibrationTemplate leidaCopia = calibraciones.get(copia.plantilla().getId()).plantilla();
        CalibrationTemplate leidoOriginal = calibraciones.get(original.plantilla().getId()).plantilla();
        assertThat(leidaCopia.getTipos()).isEmpty();
        assertThat(leidoOriginal.getTipos()).containsExactly(tipo);
        assertThat(leidaCopia.getFamilia()).isEqualTo(CalibrationFamily.BALANZAS);
        Set<UUID> deLaCopia = identificadores(leidaCopia);
        Set<UUID> delOriginal = identificadores(leidoOriginal);
        assertThat(deLaCopia).hasSameSizeAs(delOriginal).doesNotContainAnyElementsOf(delOriginal);
        assertThat(leidaCopia.getParametros().getFirst().pruebas()).extracting(CalibrationTest::forma)
                .containsExactly(CalibrationShape.EXACTITUD, CalibrationShape.POSICIONES,
                        CalibrationShape.REPETIBILIDAD);
        assertThat(leidaCopia.getParametros().getFirst().pruebas().getFirst().puntos())
                .extracting(CalibrationPoint::valor)
                .containsExactly(new BigDecimal("40.000000"), new BigDecimal("120.000000"));
    }

    private static Set<UUID> identificadores(CalibrationTemplate plantilla) {
        Set<UUID> ids = new HashSet<>();
        ids.add(plantilla.getId());
        for (CalibrationParameter parametro : plantilla.getParametros()) {
            ids.add(parametro.id());
            for (CalibrationTest prueba : parametro.pruebas()) {
                ids.add(prueba.id());
                prueba.puntos().forEach(punto -> ids.add(punto.id()));
            }
        }
        return ids;
    }
}
