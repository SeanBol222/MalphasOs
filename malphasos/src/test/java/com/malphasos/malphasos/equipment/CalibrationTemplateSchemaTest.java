package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * V70, la plantilla de calibración de cada tipo y la incertidumbre de cada patrón (2026-12-10), V71, el punto
 * libre, y V75, la calibración compartida entre tipos: lo que las siete tablas rechazan, contra un PostgreSQL real. Cada prueba falla contra un esquema sin su regla. Un
 * rechazo aborta la transacción de PostgreSQL, así que cada prueba lleva uno solo, al final.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationTemplateSchemaTest {

    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID tipo;
    private UUID calibracion;
    private UUID unidad;
    private UUID parametro;
    private UUID prueba;

    @BeforeEach
    void unTipoConSuPlantilla() {
        tipo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                        + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'D', 'C', 'T')",
                tipo, "Tipo " + System.nanoTime());
        unidad = jdbcTemplate.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 1", UUID.class);
        calibracion = calibracion("Calibración " + System.nanoTime(), "TERMOMETRIA", true);
        parametro = parametro("Masa", 1);
        prueba = prueba(parametro, "EXACTITUD", 1, null);
    }

    private UUID calibracion(String nombre, String familia, boolean vigente) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO plantilla_calibracion (k_id_plantilla_calibracion, n_nombre, n_familia,"
                        + " t_metodo_calibracion, b_estado_activo) VALUES (?, ?, ?, 'Método', ?)",
                id, nombre, familia, vigente);

        return id;
    }

    private UUID otroTipo() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                        + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'D', 'C', 'T')",
                id, "Otro " + System.nanoTime());

        return id;
    }

    private void asociar(UUID deTipo, UUID aCalibracion) {
        jdbcTemplate.update("INSERT INTO tipo_equipo_calibracion (k_id_tipo_equipo, k_id_plantilla_calibracion)"
                + " VALUES (?, ?)", deTipo, aCalibracion);
    }

    private UUID parametro(String nombre, int orden) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO parametro_calibracion (k_id_parametro_calibracion, k_id_plantilla_calibracion, n_nombre,"
                        + " k_id_unidad_medida, i_orden) VALUES (?, ?, ?, ?, ?)",
                id, calibracion, nombre, unidad, orden);

        return id;
    }

    private UUID prueba(UUID deParametro, String forma, int repeticiones, BigDecimal carga) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO prueba_calibracion (k_id_prueba_calibracion, k_id_parametro_calibracion, n_forma,"
                        + " i_repeticiones, d_carga) VALUES (?, ?, ?, ?, ?)",
                id, deParametro, forma, repeticiones, carga);

        return id;
    }

    private UUID punto(UUID dePrueba, int orden, BigDecimal valor, String posicion, BigDecimal emp) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO punto_calibracion (k_id_punto_calibracion, k_id_prueba_calibracion, i_orden,"
                        + " d_valor, n_posicion, d_emp) VALUES (?, ?, ?, ?, ?, ?)",
                id, dePrueba, orden, valor, posicion, emp);

        return id;
    }

    private UUID patron() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                        + " f_vencimiento_certificado) VALUES (?, 'Patrón', ?, 'C-1', ?)",
                id, "S-" + System.nanoTime(), LocalDate.of(2030, 1, 1));

        return id;
    }

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }

    @Test
    @DisplayName("el método de la plantilla no puede quedar en blanco")
    void metodoNoEnBlanco() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO plantilla_calibracion (k_id_plantilla_calibracion, n_nombre, n_familia,"
                                + " t_metodo_calibracion) VALUES (?, ?, 'BALANZAS', '  ')",
                        UUID.randomUUID(), "Otra " + System.nanoTime()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_plantilla_calibracion_metodo");
    }

    @Test
    @DisplayName("un parámetro es de una calibración que existe")
    void parametroDeUnaCalibracion() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO parametro_calibracion (k_id_parametro_calibracion, k_id_plantilla_calibracion,"
                                + " n_nombre, k_id_unidad_medida, i_orden) VALUES (?, ?, 'Masa', ?, 1)",
                        UUID.randomUUID(), UUID.randomUUID(), unidad))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_parametro_calibracion_plantilla");
    }

    @Test
    @DisplayName("V75: el nombre de una calibración no puede quedar en blanco")
    void nombreDeLaCalibracionNoEnBlanco() {
        assertThatThrownBy(() -> calibracion("   ", "BALANZAS", true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_plantilla_calibracion_nombre");
    }

    @Test
    @DisplayName("V75: el nombre es obligatorio")
    void nombreObligatorio() {
        assertThatThrownBy(() -> calibracion(null, "BALANZAS", true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("n_nombre");
    }

    @Test
    @DisplayName("V75: una familia que no es de las dos se rechaza")
    void familiaDesconocida() {
        assertThatThrownBy(() -> calibracion("Presión " + System.nanoTime(), "PRESION", true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_plantilla_calibracion_familia");
    }

    @Test
    @DisplayName("V75: la familia es obligatoria")
    void familiaObligatoria() {
        assertThatThrownBy(() -> calibracion("Sin familia " + System.nanoTime(), null, true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("n_familia");
    }

    @Test
    @DisplayName("V75: dos calibraciones vigentes no se llaman igual, sin mirar mayúsculas ni espacios")
    void nombreUnicoDeLaCalibracion() {
        calibracion("Bascula de piso", "BALANZAS", true);

        assertThatThrownBy(() -> calibracion("  BASCULA DE PISO ", "BALANZAS", true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_plantilla_calibracion_nombre");
    }

    @Test
    @DisplayName("V75: el nombre de una calibración retirada se puede volver a usar, y dos retiradas pueden compartirlo")
    void nombreDeUnaRetiradaSeReusa() {
        calibracion("Gramera", "BALANZAS", false);
        calibracion("Gramera", "BALANZAS", false);

        assertThatCode(() -> calibracion("Gramera", "BALANZAS", true)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("V75: un tipo se calibra con una calibración como mucho")
    void unTipoUnaCalibracion() {
        asociar(tipo, calibracion);
        UUID otra = calibracion("Otra " + System.nanoTime(), "BALANZAS", true);

        assertThatThrownBy(() -> asociar(tipo, otra))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("PK_tipo_equipo_calibracion");
    }

    @Test
    @DisplayName("V75: una calibración se asocia a varios tipos")
    void unaCalibracionVariosTipos() {
        asociar(tipo, calibracion);

        assertThatCode(() -> asociar(otroTipo(), calibracion)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("V75: la asociación es de una calibración que existe")
    void asociacionDeUnaCalibracion() {
        assertThatThrownBy(() -> asociar(tipo, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_tipo_equipo_calibracion_plantilla");
    }

    @Test
    @DisplayName("V75: la asociación es de un tipo que existe")
    void asociacionDeUnTipo() {
        assertThatThrownBy(() -> asociar(UUID.randomUUID(), calibracion))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_tipo_equipo_calibracion_tipo");
    }

    @Test
    @DisplayName("el nombre del parámetro no puede quedar en blanco")
    void nombreDelParametroNoEnBlanco() {
        assertThatThrownBy(() -> parametro("   ", 2))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_parametro_calibracion_nombre");
    }

    @Test
    @DisplayName("el orden del parámetro empieza en 1")
    void ordenDelParametro() {
        assertThatThrownBy(() -> parametro("Otro", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_parametro_calibracion_orden");
    }

    @Test
    @DisplayName("dos parámetros vigentes de un tipo no se llaman igual, sin mirar mayúsculas ni espacios")
    void nombreUnicoDelParametro() {
        assertThatThrownBy(() -> parametro("  MASA ", 2))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_parametro_calibracion_nombre");
    }

    @Test
    @DisplayName("el nombre de un parámetro retirado se puede volver a usar")
    void nombreDeUnRetiradoSeReusa() {
        jdbcTemplate.update(
                "UPDATE parametro_calibracion SET b_estado_activo = false WHERE k_id_parametro_calibracion = ?",
                parametro);

        assertThatCode(() -> parametro("Masa", 1)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("dos parámetros vigentes de un tipo no tienen el mismo orden")
    void ordenUnicoDelParametro() {
        assertThatThrownBy(() -> parametro("Volumen", 1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_parametro_calibracion_orden");
    }

    @Test
    @DisplayName("un parámetro tiene una sola prueba vigente de cada forma")
    void unaPruebaPorForma() {
        assertThatThrownBy(() -> prueba(parametro, "EXACTITUD", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("una forma que no es de las tres se rechaza")
    void formaDesconocida() {
        assertThatThrownBy(() -> prueba(parametro, "LINEALIDAD", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la exactitud lee una vez por punto")
    void exactitudUnaLectura() {
        UUID otro = parametro("Volumen", 2);

        assertThatThrownBy(() -> prueba(otro, "EXACTITUD", 2, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la exactitud no lleva carga")
    void exactitudSinCarga() {
        UUID otro = parametro("Volumen", 2);

        assertThatThrownBy(() -> prueba(otro, "EXACTITUD", 1, n("10")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la repetibilidad lee de 2 a 30 veces, y ninguna cifra fuera de ese rango")
    void repetibilidadEntreDosYTreinta() {
        UUID a = parametro("Volumen", 2);
        UUID b = parametro("Presión", 3);
        prueba(a, "REPETIBILIDAD", 2, null);
        prueba(b, "REPETIBILIDAD", 30, null);
        UUID c = parametro("Otro", 4);

        assertThatThrownBy(() -> prueba(c, "REPETIBILIDAD", 31, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la repetibilidad no se queda en una lectura")
    void repetibilidadNoUna() {
        assertThatThrownBy(() -> prueba(parametro, "REPETIBILIDAD", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la repetibilidad no lleva carga")
    void repetibilidadSinCarga() {
        assertThatThrownBy(() -> prueba(parametro, "REPETIBILIDAD", 5, n("10")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("las posiciones llevan una carga positiva, y una sola lectura")
    void posicionesConCarga() {
        UUID otro = parametro("Excentricidad", 2);

        assertThatCode(() -> prueba(otro, "POSICIONES", 1, n("0.5"))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("las posiciones sin carga se rechazan")
    void posicionesSinCarga() {
        UUID otro = parametro("Excentricidad", 2);

        assertThatThrownBy(() -> prueba(otro, "POSICIONES", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("la carga de las posiciones no es cero")
    void posicionesCargaPositiva() {
        UUID otro = parametro("Excentricidad", 2);

        assertThatThrownBy(() -> prueba(otro, "POSICIONES", 1, n("0")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("las posiciones leen una vez por punto")
    void posicionesUnaLectura() {
        UUID otro = parametro("Excentricidad", 2);

        assertThatThrownBy(() -> prueba(otro, "POSICIONES", 3, n("0.5")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_prueba_calibracion_forma");
    }

    @Test
    @DisplayName("un punto con valor entra, con la cuarta cifra decimal intacta")
    void puntoConValor() {
        UUID id = punto(prueba, 1, n("0.0001"), null, n("0.0002"));

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT d_valor FROM punto_calibracion WHERE k_id_punto_calibracion = ?",
                        BigDecimal.class, id))
                .isEqualByComparingTo("0.0001");
    }

    @Test
    @DisplayName("un punto con posición entra sin valor, y nace sin interpolar y vigente")
    void puntoConPosicion() {
        UUID id = punto(prueba, 1, null, "Centro", n("0.1"));

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT b_emp_interpolado, b_estado_activo FROM punto_calibracion"
                                + " WHERE k_id_punto_calibracion = ?", id))
                .containsEntry("b_emp_interpolado", false)
                .containsEntry("b_estado_activo", true);
    }

    @Test
    @DisplayName("un punto con valor y posición a la vez se rechaza (V71)")
    void puntoConLosDos() {
        assertThatThrownBy(() -> punto(prueba, 1, n("1"), "Centro", n("0.1")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_punto_calibracion_posicion_sin_valor");
    }

    @Test
    @DisplayName("un punto sin valor ni posición entra: es un punto libre, y conserva su EMP (V71)")
    void puntoLibre() {
        UUID id = punto(prueba, 1, null, null, n("0.5"));

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT d_valor, n_posicion, d_emp FROM punto_calibracion WHERE k_id_punto_calibracion = ?",
                        id))
                .containsEntry("d_valor", null)
                .containsEntry("n_posicion", null);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT d_emp FROM punto_calibracion WHERE k_id_punto_calibracion = ?", BigDecimal.class, id))
                .isEqualByComparingTo("0.5");
    }

    @Test
    @DisplayName("dos puntos libres de una prueba se distinguen por su orden, y no lo comparten (V71)")
    void puntosLibresPorOrden() {
        punto(prueba, 1, null, null, n("0.5"));
        punto(prueba, 2, null, null, n("0.5"));

        assertThatThrownBy(() -> punto(prueba, 2, null, null, n("0.5")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_punto_calibracion_orden");
    }

    @Test
    @DisplayName("la posición de un punto no puede quedar en blanco (V71)")
    void posicionNoEnBlanco() {
        assertThatThrownBy(() -> punto(prueba, 1, null, "   ", n("0.1")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_punto_calibracion_posicion_sin_valor");
    }

    @Test
    @DisplayName("la restricción de V70 ya no existe: su nombre decía que el valor o la posición era obligatorio")
    void restriccionAnteriorRetirada() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_constraint WHERE conname = 'CHK_punto_calibracion_valor_o_posicion'",
                        Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("el error máximo permitido de un punto es positivo")
    void empPositivo() {
        assertThatThrownBy(() -> punto(prueba, 1, n("1"), null, n("0")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_punto_calibracion_emp");
    }

    @Test
    @DisplayName("el orden de un punto empieza en 1")
    void ordenDelPunto() {
        assertThatThrownBy(() -> punto(prueba, 0, n("1"), null, n("0.1")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_punto_calibracion_orden");
    }

    @Test
    @DisplayName("dos puntos de una prueba pueden repetir el valor: una subida y bajada lo hace")
    void sinUnicoPorValor() {
        punto(prueba, 1, n("50"), null, n("0.1"));

        assertThatCode(() -> punto(prueba, 2, n("50"), null, n("0.1"))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("dos puntos vigentes de una prueba no tienen el mismo orden")
    void ordenUnicoDelPunto() {
        punto(prueba, 1, n("50"), null, n("0.1"));

        assertThatThrownBy(() -> punto(prueba, 1, n("60"), null, n("0.1")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_punto_calibracion_orden");
    }

    @Test
    @DisplayName("dos posiciones vigentes de una prueba no se llaman igual, sin mirar mayúsculas ni espacios")
    void posicionUnica() {
        punto(prueba, 1, null, "Centro", n("0.1"));

        assertThatThrownBy(() -> punto(prueba, 2, null, " CENTRO ", n("0.1")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_punto_calibracion_posicion");
    }

    @Test
    @DisplayName("un patrón no se repite en un parámetro")
    void patronUnicoEnUnParametro() {
        UUID patron = patron();
        jdbcTemplate.update(
                "INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)"
                        + " VALUES (?, ?)", parametro, patron);

        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)"
                                + " VALUES (?, ?)", parametro, patron))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("PK_patron_parametro_calibracion");
    }

    @Test
    @DisplayName("el patrón de un parámetro existe")
    void patronDeUnParametroExiste() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)"
                                + " VALUES (?, ?)", parametro, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_patron_parametro_calibracion_patron");
    }

    private void incertidumbre(UUID patron, String u, String k) {
        jdbcTemplate.update(
                "INSERT INTO incertidumbre_patron (k_id_equipo_patron, k_id_unidad_medida, d_incertidumbre,"
                        + " d_factor_cobertura) VALUES (?, ?, ?, ?)",
                patron, unidad, n(u), n(k));
    }

    @Test
    @DisplayName("el factor de cobertura de una incertidumbre nace en 2")
    void factorPorDefecto() {
        UUID patron = patron();
        jdbcTemplate.update(
                "INSERT INTO incertidumbre_patron (k_id_equipo_patron, k_id_unidad_medida, d_incertidumbre)"
                        + " VALUES (?, ?, 0.5)", patron, unidad);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT d_factor_cobertura FROM incertidumbre_patron WHERE k_id_equipo_patron = ?",
                        BigDecimal.class, patron))
                .isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("una incertidumbre es positiva")
    void incertidumbrePositiva() {
        UUID patron = patron();

        assertThatThrownBy(() -> incertidumbre(patron, "0", "2"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_incertidumbre_patron_valores");
    }

    @Test
    @DisplayName("el factor de cobertura no baja de 1")
    void factorDeCoberturaDesdeUno() {
        UUID patron = patron();

        assertThatThrownBy(() -> incertidumbre(patron, "0.5", "0.99"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_incertidumbre_patron_valores");
    }

    @Test
    @DisplayName("el factor de cobertura de 1 cabe, y también el mayor que admite la columna")
    void factorDeCoberturaEnLosBordes() {
        UUID patron = patron();

        incertidumbre(patron, "0.5", "1");

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT d_factor_cobertura FROM incertidumbre_patron WHERE k_id_equipo_patron = ?",
                        BigDecimal.class, patron))
                .isEqualByComparingTo("1");
        incertidumbre(patron(), "99999999.999999", "99.99");
        assertThatThrownBy(() -> incertidumbre(patron(), "99999999.999999", "100"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un patrón declara una sola incertidumbre por unidad")
    void unaIncertidumbrePorUnidad() {
        UUID patron = patron();
        incertidumbre(patron, "0.5", "2");

        assertThatThrownBy(() -> incertidumbre(patron, "0.7", "2"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("PK_incertidumbre_patron");
    }
}
