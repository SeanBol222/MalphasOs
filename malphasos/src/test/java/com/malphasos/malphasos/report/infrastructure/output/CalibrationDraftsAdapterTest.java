package com.malphasos.malphasos.report.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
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
 * Cuántos borradores de calibración abiertos con datos tiene cada tipo (V75, E6), contra PostgreSQL real: lo que
 * cuenta es un borrador vigente cuya sección de calibración tiene algún parámetro, por la cadena reporte → equipo del
 * cliente → modelo → equipo → tipo.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationDraftsAdapterTest {

    private static final String CON_DATOS = """
            {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [],
             "calibracion": {"parametros": [{"idParametro": "%s", "puntos": []}]}}
            """.formatted(UUID.randomUUID());
    private static final String SECCION_VACIA = """
            {"version": 2, "pasos": [], "accesorios": [], "verificaciones": [], "calibracion": {"parametros": []}}
            """;
    private static final String SIN_SECCION = """
            {"version": 2, "pasos": [], "accesorios": [], "verificaciones": []}
            """;

    @Autowired private CalibrationDraftsAdapter adapter;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID area;
    private UUID sede;
    private UUID fabricante;
    private int equipos;

    @BeforeEach
    void unCliente() {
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
                + " VALUES (?, ?, 'NIT_juridico', ?)", cliente, String.valueOf(1_000_000_000L + System.nanoTime() % 9_000_000_000L),
                "Hospital " + System.nanoTime());
        sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente,"
                + " k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Urgencias', ?)", area, sede);
    }

    /** Un tipo con un modelo, listo para que sus equipos tengan reportes. */
    private UUID unTipo() {
        UUID tipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'd', 'r', 'ELECTRONICA')",
                tipo, "Tipo " + System.nanoTime());
        return tipo;
    }

    /** Un modelo de ese tipo, de una marca nueva: un equipo del catálogo es uno por tipo y marca. */
    private UUID unModeloDe(UUID tipo) {
        UUID marca = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca,
                "Marca " + System.nanoTime());
        UUID equipo = UUID.randomUUID();
        UUID modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                equipo, tipo, marca);
        jdbcTemplate.update("INSERT INTO modelo (k_id_modelo, k_id_fabricante, k_id_equipo, n_nombre_modelo)"
                + " VALUES (?, ?, ?, ?)", modelo, fabricante, equipo, "Modelo " + System.nanoTime());
        return modelo;
    }

    /** Un reporte de un equipo nuevo de ese modelo, con ese estado y ese contenido. */
    private void unReporte(UUID modelo, String estado, boolean vigente, String contenido) {
        equipos++;
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio) VALUES (?, ?, ?, ?)", equipo, "SN-" + System.nanoTime() + "-" + equipos,
                modelo, area);
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion) VALUES (?, ?, DATE '2026-12-10', 'ANUAL',"
                + " 'CALIBRACION', 'EN_EJECUCION')", orden, sede);
        boolean cerrado = estado.equals("FINALIZADO");
        jdbcTemplate.update("INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_resultado, f_finalizado, t_documento, t_contenido,"
                + " b_estado_activo) VALUES (?, ?, ?, ?, ?, ?::timestamp, ?::jsonb, ?::jsonb, ?)",
                UUID.randomUUID(), orden, equipo, estado, cerrado ? "OPERATIVO" : null,
                cerrado ? "2026-12-10 09:00" : null, cerrado ? "{}" : null, contenido, vigente);
    }

    @Test
    @DisplayName("cuenta por tipo los borradores vigentes con algún parámetro de calibración")
    void cuentaLosBorradoresConDatos() {
        UUID bascula = unTipo();
        UUID termometro = unTipo();
        UUID deBascula = unModeloDe(bascula);
        UUID otroDeBascula = unModeloDe(bascula);
        UUID deTermometro = unModeloDe(termometro);
        unReporte(deBascula, "BORRADOR", true, CON_DATOS);
        unReporte(otroDeBascula, "BORRADOR", true, CON_DATOS);
        unReporte(deTermometro, "BORRADOR", true, CON_DATOS);

        assertThat(adapter.openDraftsWithDataByType(List.of(bascula, termometro)))
                .containsEntry(bascula, 2)
                .containsEntry(termometro, 1)
                .hasSize(2);
    }

    @Test
    @DisplayName("no cuentan: la sección de calibración vacía, sin sección, un reporte cerrado ni uno retirado")
    void noCuentan() {
        UUID tipo = unTipo();
        UUID modelo = unModeloDe(tipo);
        unReporte(modelo, "BORRADOR", true, SECCION_VACIA);
        unReporte(modelo, "BORRADOR", true, SIN_SECCION);
        unReporte(modelo, "FINALIZADO", true, CON_DATOS);
        unReporte(modelo, "BORRADOR", false, CON_DATOS);

        assertThat(adapter.openDraftsWithDataByType(List.of(tipo))).isEmpty();
    }

    @Test
    @DisplayName("solo responde por los tipos pedidos, y sin tipos no consulta nada")
    void soloLosPedidos() {
        UUID pedido = unTipo();
        UUID otro = unTipo();
        unReporte(unModeloDe(pedido), "BORRADOR", true, CON_DATOS);
        unReporte(unModeloDe(otro), "BORRADOR", true, CON_DATOS);

        assertThat(adapter.openDraftsWithDataByType(List.of(pedido))).containsOnlyKeys(pedido);
        assertThat(adapter.openDraftsWithDataByType(List.of())).isEmpty();
    }
}
