package com.malphasos.malphasos.report;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Un borrador guardado mientras el patrón se leía una vez por punto también en la repetibilidad —como el 14B583 de
 * desarrollo—, de la base a la respuesta del API (2026-12-16, R5): {@code t_contenido} con una {@code lecturaPatron}
 * en cada punto libre de repetibilidad se calcula sin reenviarlo, no queda obsoleto, y el error es la media del equipo
 * menos esa lectura. Todo real: la calibración se crea con su servicio, el reporte se escribe como lo dejó la pantalla
 * y se lee por {@code GET /v1/api/reports/{id}/calibration}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationStandardOncePerPointIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private CalibrationTemplateServicePort plantillas;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID tipo;
    private UUID celsius;
    private UUID area;
    private UUID sede;
    private UUID modelo;

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    @BeforeEach
    void unClienteConUnTermohigrometro() {
        celsius = jdbcTemplate.queryForObject("SELECT u.k_id_unidad_medida FROM unidad_medida u"
                + " JOIN magnitud m ON m.k_id_magnitud = u.k_id_magnitud"
                + " WHERE m.n_codigo_magnitud = 'temperatura' AND u.b_estado_activo"
                + " ORDER BY u.n_simbolo_unidad LIMIT 1", UUID.class);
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
                + " VALUES (?, 'Laboratorio', ?)", area, sede);
        tipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'd', 'r', 'ELECTRONICA')",
                tipo, "Termohigrómetro " + System.nanoTime());
        UUID fabricante = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, "Fabricante " + System.nanoTime());
        UUID marca = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca,
                "Marca " + System.nanoTime());
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                equipo, tipo, marca);
        modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO modelo (k_id_modelo, k_id_fabricante, k_id_equipo, n_nombre_modelo)"
                + " VALUES (?, ?, ?, ?)", modelo, fabricante, equipo, "Modelo " + System.nanoTime());
    }

    /**
     * Una calibración de termometría asociada al tipo: la exactitud con un nominal y un libre, y la repetibilidad con
     * tres puntos libres de cinco lecturas.
     */
    private CalibrationTemplate unaCalibracion() {
        CalibrationTemplateDetail creada = plantillas.create(new CreateCalibrationTemplateCommand(
                "Termohigrómetro " + System.nanoTime(), CalibrationFamily.TERMOMETRIA, "Comparación directa",
                List.of(new ParameterDraft(null, "Temperatura", celsius, false, List.of(
                        new TestDraft(CalibrationShape.EXACTITUD, 1, null, List.of(
                                new PointDraft(d("20"), null, d("1.5"), false),
                                new PointDraft(null, null, d("1.5"), false))),
                        new TestDraft(CalibrationShape.REPETIBILIDAD, 5, null, List.of(
                                new PointDraft(null, null, d("1.5"), false),
                                new PointDraft(null, null, d("1.5"), false),
                                new PointDraft(null, null, d("1.5"), false))))))));

        return plantillas.assignTypes(new AssignCalibrationTemplateTypesCommand(creada.plantilla().getId(),
                List.of(tipo))).plantilla();
    }

    /** Un borrador de una orden de calibración con ese contenido, tal como lo deja la pantalla. */
    private UUID unBorrador(String contenido) {
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio) VALUES (?, ?, ?, ?)", equipo, "SN-" + System.nanoTime(), modelo, area);
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion) VALUES (?, ?, DATE '2026-12-10', 'ANUAL',"
                + " 'CALIBRACION', 'EN_EJECUCION')", orden, sede);
        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_contenido, b_estado_activo)"
                + " VALUES (?, ?, ?, 'BORRADOR', ?::jsonb, true)", reporte, orden, equipo, contenido);

        return reporte;
    }

    private static String punto(UUID id, String lecturaPatron, String... lecturas) {
        StringBuilder json = new StringBuilder("{\"id\": \"" + id + "\", \"lecturaPatron\": " + lecturaPatron
                + ", \"lecturas\": [");
        for (int i = 0; i < lecturas.length; i++) {
            json.append(i == 0 ? "" : ", ").append("{\"secuencia\": ").append(i + 1).append(", \"valor\": ")
                    .append(lecturas[i]).append('}');
        }

        return json.append("]}").toString();
    }

    @Test
    @DisplayName("un borrador con una lecturaPatron en cada punto de repetibilidad, guardado así, se calcula sin"
            + " reenviarlo: nada obsoleto, E = media del equipo − patrón, también con el patrón negativo")
    void seCalculaSinReenviarlo() throws Exception {
        CalibrationTemplate plantilla = unaCalibracion();
        UUID parametro = plantilla.getParametros().getFirst().id();
        UUID nominal = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
        UUID libre = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 1).id();
        UUID r1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id();
        UUID r2 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 1).id();
        UUID r3 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 2).id();
        String contenido = """
                {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [],
                 "calibracion": {
                   "condiciones": {"temperaturaInicial": 20.1, "temperaturaFinal": 20.4, "humedadInicial": 55,
                                   "humedadFinal": 56, "presion": null},
                   "parametros": [{"id": "%s", "unidad": "%s", "resolucion": 0.1,
                     "patrones": [{"id": "%s", "unidad": "%s", "desdeOrden": false, "copiado": "2026-12-10",
                                   "nombre": "Termohigrómetro patrón", "marca": "Marca", "serie": "S-1",
                                   "certificado": "CAL-1", "vencimiento": "2099-01-01", "incertidumbre": 0.3,
                                   "factorCobertura": 2}],
                     "puntos": [%s, %s, %s, %s, %s]}]}}
                """.formatted(parametro, celsius, UUID.randomUUID(), celsius,
                punto(nominal, "null", "20.1"),
                punto(libre, "37.2", "37.0"),
                punto(r1, "19.4", "20.4", "20.5", "20.4", "20.6", "20.5"),
                punto(r2, "-10.25", "-10.1", "-10.0", "-10.1", "-10.2", "-10.1"),
                punto(r3, "30.0", "30.0", "30.0", "30.0", "30.0", "30.0"));
        UUID reporte = unBorrador(contenido);

        String r = "$.parametros[0].pruebas[?(@.forma == 'REPETIBILIDAD')].puntos[%d]";
        mockMvc.perform(get("/v1/api/reports/" + reporte + "/calibration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.congelado").value(false))
                .andExpect(jsonPath("$.parametros[0].obsoleto").value(false))
                .andExpect(jsonPath("$.faltantes", hasSize(0)))
                .andExpect(jsonPath("$.completo").value(true))
                .andExpect(jsonPath("$.avance.puntosCompletos").value(5))
                .andExpect(jsonPath(r.formatted(0) + ".lecturaPatron").value(19.4))
                .andExpect(jsonPath(r.formatted(0) + ".referencia").value(19.4))
                .andExpect(jsonPath(r.formatted(0) + ".lecturas", hasSize(1)))
                .andExpect(jsonPath(r.formatted(0) + ".completo").value(true))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.impreso.media").value("20.48"))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.impreso.error").value("1.08"))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.impreso.desviacion").value("0.084"))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.impreso.uExpandida").value("0.32"))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.conforme").value(true))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.marcado").value(false))
                .andExpect(jsonPath(r.formatted(0) + ".resultado.impreso.mediaPatron").doesNotExist())
                .andExpect(jsonPath(r.formatted(0) + ".lecturasPatron").doesNotExist())
                // El patrón negativo: x̄ = −10,1, E = −10,1 − (−10,25) = +0,15.
                .andExpect(jsonPath(r.formatted(1) + ".referencia").value(-10.25))
                .andExpect(jsonPath(r.formatted(1) + ".resultado.impreso.media").value("-10.10"))
                .andExpect(jsonPath(r.formatted(1) + ".resultado.impreso.error").value("0.15"))
                .andExpect(jsonPath(r.formatted(1) + ".resultado.conforme").value(true))
                // s = 0: cinco lecturas iguales al patrón.
                .andExpect(jsonPath(r.formatted(2) + ".resultado.impreso.error").value("0.00"))
                .andExpect(jsonPath(r.formatted(2) + ".resultado.impreso.desviacion").value("0.00"));
    }

    @Test
    @DisplayName("el mismo borrador sin la lecturaPatron de un punto de repetibilidad lo deja incompleto, y no"
            + " obsoleto: falta el patrón, no volver a enviar el parámetro")
    void sinElPatronQuedaIncompleto() throws Exception {
        CalibrationTemplate plantilla = unaCalibracion();
        UUID parametro = plantilla.getParametros().getFirst().id();
        UUID r1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id();
        String contenido = """
                {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [],
                 "calibracion": {"condiciones": null,
                   "parametros": [{"id": "%s", "unidad": "%s", "resolucion": 0.1,
                     "patrones": [{"id": "%s", "unidad": "%s", "desdeOrden": false, "copiado": "2026-12-10",
                                   "nombre": "Patrón", "serie": "S-1", "certificado": "CAL-1",
                                   "vencimiento": "2099-01-01", "incertidumbre": 0.3, "factorCobertura": 2}],
                     "puntos": [%s]}]}}
                """.formatted(parametro, celsius, UUID.randomUUID(), celsius,
                punto(r1, "null", "20.4", "20.5", "20.4", "20.6", "20.5"));
        UUID reporte = unBorrador(contenido);

        String r = "$.parametros[0].pruebas[1].puntos[0]";
        mockMvc.perform(get("/v1/api/reports/" + reporte + "/calibration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parametros[0].obsoleto").value(false))
                .andExpect(jsonPath("$.parametros[0].pruebas[1].forma").value("REPETIBILIDAD"))
                .andExpect(jsonPath(r + ".lecturas", hasSize(5)))
                .andExpect(jsonPath(r + ".completo").value(false))
                .andExpect(jsonPath(r + ".resultado").value(nullValue()));
    }
}
