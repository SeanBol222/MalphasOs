package com.malphasos.malphasos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.CodigoIsoLibre;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Una lectura por punto (V74, 2026-12-14) de punta a punta por el API, con el servicio de verdad y un PostgreSQL
 * real: qué responde el servidor a una segunda lectura en un punto —el diseño pide «el mismo código que hoy» y
 * nadie lo había comprobado por HTTP— y que un oxímetro con los puntos 85, 95, 98 y 98 %SpO2 recibe cuatro
 * lecturas, una en cada 98, y las devuelve con su documento en ese orden.
 *
 * <p>Borra por identificador lo que inserta, en orden inverso: la base de Testcontainers es compartida.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OneReadingPerPointHttpTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;

    /** Lo insertado, para borrarlo al revés: tabla, columna de la llave y valor. */
    private final List<Object[]> insertados = new ArrayList<>();

    private UUID reporte;
    private UUID verificacion;
    private final UUID[] puntos = new UUID[4];

    private static String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private UUID insertar(String tabla, String llave, String sql, Object... argumentos) {
        jdbcTemplate.update(sql, argumentos);
        UUID id = (UUID) argumentos[0];
        insertados.add(new Object[] {tabla, llave, id});
        return id;
    }

    @BeforeEach
    void unOximetroEnUnaOrdenEnEjecucion() {
        UUID cliente = insertar("cliente", "k_id_cliente",
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)"
                        + " VALUES (?, ?, 'NIT_juridico', ?)", UUID.randomUUID(), unico(), "Clinica " + unico());
        UUID pais = insertar("pais", "k_id_pais", "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                UUID.randomUUID(), CodigoIsoLibre.en(jdbcTemplate), "Pais " + unico());
        UUID ciudad = insertar("ciudad", "k_id_ciudad",
                "INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                UUID.randomUUID(), "Ciudad " + unico(), pais);
        UUID sede = insertar("sede", "k_id_sede", "INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera,"
                + " t_numero, k_id_cliente, k_id_ciudad) VALUES (?, ?, '1', '2', '3', ?, ?)",
                UUID.randomUUID(), "Sede " + unico(), cliente, ciudad);
        UUID area = insertar("area_servicio", "k_id_area_servicio",
                "INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                UUID.randomUUID(), "Area " + unico(), sede);
        UUID tipo = insertar("tipo_equipo", "k_id_tipo_equipo", "INSERT INTO tipo_equipo (k_id_tipo_equipo,"
                + " n_nombre_tipo_equipo, t_definicion_tecnica, t_recomendaciones_cuidado, t_tecnologia_predominante)"
                + " VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')", UUID.randomUUID(), "Oximetro " + unico());
        verificacion = UUID.randomUUID();
        int filas = jdbcTemplate.update("INSERT INTO verificacion_tipo_equipo (k_id_verificacion, k_id_tipo_equipo,"
                + " k_id_unidad_medida, n_modalidad_verificacion, d_tolerancia) SELECT ?, ?, k_id_unidad_medida,"
                + " 'patron_constante', 2 FROM unidad_medida WHERE n_simbolo_unidad = '%SpO2' LIMIT 1",
                verificacion, tipo);
        assertThat(filas).describedAs("la unidad %SpO2 esta sembrada").isEqualTo(1);
        insertados.add(new Object[] {"verificacion_tipo_equipo", "k_id_verificacion", verificacion});
        String[] valores = {"85", "95", "98", "98"};
        for (int i = 0; i < valores.length; i++) {
            puntos[i] = insertar("punto_verificacion", "k_id_punto_verificacion",
                    "INSERT INTO punto_verificacion (k_id_punto_verificacion, k_id_verificacion, i_orden, d_valor)"
                            + " VALUES (?, ?, ?, ?::numeric)", UUID.randomUUID(), verificacion, i + 1, valores[i]);
        }
        UUID marca = insertar("marca", "k_id_marca", "INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)",
                UUID.randomUUID(), "Marca " + unico());
        UUID equipo = insertar("equipo", "k_id_equipo",
                "INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                UUID.randomUUID(), tipo, marca);
        UUID fabricante = insertar("fabricante", "k_id_fabricante",
                "INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                UUID.randomUUID(), "Fabricante " + unico());
        UUID modelo = insertar("modelo", "k_id_modelo", "INSERT INTO modelo (k_id_modelo, n_nombre_modelo,"
                + " k_id_fabricante, k_id_equipo) VALUES (?, ?, ?, ?)", UUID.randomUUID(), "Modelo " + unico(),
                fabricante, equipo);
        UUID orden = insertar("orden_trabajo", "k_id_orden_trabajo", "INSERT INTO orden_trabajo (k_id_orden_trabajo,"
                + " k_id_sede, f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio, t_estado_ejecucion)"
                + " VALUES (?, ?, ?, 'ANUAL', 'PREVENTIVO', 'EN_EJECUCION')", UUID.randomUUID(), sede, LocalDate.now());
        UUID unidad = insertar("equipo_cliente", "k_id_equipo_cliente", "INSERT INTO equipo_cliente"
                + " (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), "Serie-" + unico(), modelo, area);
        reporte = insertar("reporte_servicio", "k_id_reporte_servicio", "INSERT INTO reporte_servicio"
                + " (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente, t_estado_reporte)"
                + " VALUES (?, ?, ?, 'BORRADOR')", UUID.randomUUID(), orden, unidad);
    }

    @AfterEach
    void borrarLoInsertado() {
        for (int i = insertados.size() - 1; i >= 0; i--) {
            Object[] fila = insertados.get(i);
            jdbcTemplate.update("DELETE FROM " + fila[0] + " WHERE " + fila[1] + " = ?", fila[2]);
        }
    }

    private static String lectura(UUID verificacion, UUID punto, int secuencia, String patron, String equipo) {
        return """
                {"idVerificacion": "%s", "idPuntoVerificacion": "%s", "secuencia": %d,
                 "valorPatron": %s, "valorEquipo": %s}""".formatted(verificacion, punto, secuencia, patron, equipo);
    }

    private String lecturas(String... cada) {
        return "{\"lecturas\": [" + String.join(", ", cada) + "]}";
    }

    @Test
    @DisplayName("una segunda lectura en un punto responde 400 con ERR_SERVICE_REPORT_002 y no guarda nada")
    void segundaLecturaEnUnPunto() throws Exception {
        mockMvc.perform(patch("/v1/api/reports/" + reporte + "/verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lecturas(lectura(verificacion, puntos[2], 2, "98", "97"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_002"))
                .andExpect(jsonPath("$.details[0]").value(containsString("una sola lectura")))
                .andExpect(jsonPath("$.details[0]").value(containsString("la numero 2")));

        assertThat(jdbcTemplate.queryForObject("SELECT jsonb_array_length(t_contenido -> 'verificaciones')"
                + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?", Integer.class, reporte)).isZero();
    }

    @Test
    @DisplayName("dos lecturas en el mismo punto en una peticion se rechazan con 400, sin guardar ninguna")
    void dosEnElMismoPunto() throws Exception {
        mockMvc.perform(patch("/v1/api/reports/" + reporte + "/verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lecturas(lectura(verificacion, puntos[2], 1, "98", "98"),
                                lectura(verificacion, puntos[2], 1, "98", "97"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_002"));
    }

    @Test
    @DisplayName("85, 95, 98 y 98: cuatro lecturas, una en cada 98, y el documento los lleva en ese orden sin cantidad")
    void unaEnCadaNoventaYOcho() throws Exception {
        mockMvc.perform(patch("/v1/api/reports/" + reporte + "/verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lecturas(lectura(verificacion, puntos[3], 1, "98", "96"),
                                lectura(verificacion, puntos[0], 1, "85", "86"),
                                lectura(verificacion, puntos[2], 1, "98", "98"),
                                lectura(verificacion, puntos[1], 1, "95", "95"))))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForList("SELECT l ->> 'punto' FROM reporte_servicio r,"
                + " jsonb_array_elements(r.t_contenido -> 'verificaciones' -> 0 -> 'lecturas') l"
                + " WHERE r.k_id_reporte_servicio = ?", String.class, reporte))
                .containsExactlyInAnyOrder(puntos[0].toString(), puntos[1].toString(), puntos[2].toString(),
                        puntos[3].toString());

        mockMvc.perform(get("/v1/api/reports/" + reporte + "/document"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificaciones[0].cantidadDatos").value(nullValue()))
                .andExpect(jsonPath("$.verificaciones[0].puntos[0].id").value(puntos[0].toString()))
                .andExpect(jsonPath("$.verificaciones[0].puntos[1].id").value(puntos[1].toString()))
                .andExpect(jsonPath("$.verificaciones[0].puntos[2].id").value(puntos[2].toString()))
                .andExpect(jsonPath("$.verificaciones[0].puntos[3].id").value(puntos[3].toString()));
    }
}
