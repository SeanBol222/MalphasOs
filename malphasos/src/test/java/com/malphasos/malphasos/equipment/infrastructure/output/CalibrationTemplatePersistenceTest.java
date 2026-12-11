package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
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
 * La plantilla de calibración contra PostgreSQL real (V70): ida y vuelta, y sobre todo el orden de
 * escritura. Cuatro índices únicos son parciales y no se pueden diferir, así que reordenar, intercambiar
 * nombres o sustituir una fila por otra en el mismo guardado es lo que se prueba aquí y no en el dominio.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CalibrationTemplatePersistenceTest {

    private static final String METODO = "Comparación directa";

    @Autowired private CalibrationTemplatePersistenceAdapter adapter;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID tipo;
    private UUID unidad;

    @BeforeEach
    void unTipo() {
        tipo = unTipoNuevo();
        unidad = jdbcTemplate.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 1", UUID.class);
    }

    private UUID unTipoNuevo() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante)
                VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')
                """,
                id, "Tipo " + System.nanoTime());

        return id;
    }

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }

    private static PointDraft valor(String valor, String emp) {
        return new PointDraft(n(valor), null, n(emp), false);
    }

    private static PointDraft posicion(String nombre) {
        return new PointDraft(null, nombre, n("0.1"), false);
    }

    /** Sin pruebas dichas lleva una de exactitud: un parámetro sin ninguna no es válido. */
    private ParameterDraft parametro(UUID id, String nombre, TestDraft... pruebas) {
        return new ParameterDraft(id, nombre, unidad, false,
                pruebas.length == 0 ? List.of(exactitud(valor("1", "1"))) : List.of(pruebas));
    }

    private static TestDraft exactitud(PointDraft... puntos) {
        return new TestDraft(CalibrationShape.EXACTITUD, null, null, List.of(puntos));
    }

    /** Declara sobre lo que hay en la base y guarda, como hace el servicio. */
    private CalibrationTemplate declarar(UUID deTipo, String metodo, ParameterDraft... parametros) {
        CalibrationTemplate plantilla = adapter.findByType(deTipo);
        plantilla.declare(metodo, List.of(parametros));

        return adapter.save(plantilla);
    }

    private static ParameterDraft comoEstaba(CalibrationParameter actual) {
        return new ParameterDraft(actual.id(), actual.nombre(), actual.idUnidad(), actual.resolucionEnCero(),
                actual.pruebas().stream()
                        .map(prueba -> new TestDraft(prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                prueba.puntos().stream()
                                        .map(punto -> new PointDraft(
                                                punto.valor(), punto.posicion(), punto.emp(), punto.empInterpolado()))
                                        .toList()))
                        .toList());
    }

    private int parametrosDelTipo(boolean activos) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM parametro_calibracion WHERE k_id_tipo_equipo = ? AND b_estado_activo = ?",
                Integer.class, tipo, activos);
    }

    private int pruebasDelTipo(boolean activas) {
        return jdbcTemplate.queryForObject(
                """
                SELECT count(*) FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pr.b_estado_activo = ?
                """, Integer.class, tipo, activas);
    }

    private int puntosDelTipo(boolean activos) {
        return jdbcTemplate.queryForObject(
                """
                SELECT count(*) FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pu.b_estado_activo = ?
                """, Integer.class, tipo, activos);
    }

    @Test
    @DisplayName("un tipo sin plantilla se lee vacío, sin método")
    void vacia() {
        CalibrationTemplate plantilla = adapter.findByType(tipo);

        assertThat(plantilla.getIdTipoEquipo()).isEqualTo(tipo);
        assertThat(plantilla.declarada()).isFalse();
        assertThat(plantilla.getMetodo()).isNull();
    }

    @Test
    @DisplayName("ida y vuelta de las tres formas, con carga, posiciones, la marca de interpolado y cuatro decimales")
    void idaYVuelta() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                new ParameterDraft(null, "Masa", unidad, true, List.of(
                        new TestDraft(CalibrationShape.REPETIBILIDAD, 10, null,
                                List.of(new PointDraft(n("100"), null, n("0.0005"), true))),
                        new TestDraft(CalibrationShape.POSICIONES, null, n("50.5"),
                                List.of(posicion("Centro"), posicion("Esquina"))),
                        exactitud(valor("0.0001", "0.0002"), valor("200", "0.5")))));

        CalibrationTemplate leida = adapter.findByType(tipo);

        assertThat(leida.getMetodo()).isEqualTo(METODO);
        assertThat(leida.getParametros()).isEqualTo(guardada.getParametros());
        CalibrationParameter masa = leida.getParametros().getFirst();
        assertThat(masa.resolucionEnCero()).isTrue();
        assertThat(masa.pruebas()).extracting(CalibrationTest::forma).containsExactly(
                CalibrationShape.EXACTITUD, CalibrationShape.POSICIONES, CalibrationShape.REPETIBILIDAD);
        assertThat(masa.pruebas().get(0).puntos().getFirst().valor()).isEqualByComparingTo("0.0001");
        assertThat(masa.pruebas().get(1).carga()).isEqualByComparingTo("50.5");
        assertThat(masa.pruebas().get(1).puntos()).extracting(CalibrationPoint::posicion)
                .containsExactly("Centro", "Esquina");
        assertThat(masa.pruebas().get(2).repeticiones()).isEqualTo(10);
        assertThat(masa.pruebas().get(2).puntos().getFirst().empInterpolado()).isTrue();
    }

    @Test
    @DisplayName("ida y vuelta de puntos libres junto a uno con nominal; volver a declararlos igual no toca sus filas"
            + " (V71)")
    void puntosLibres() {
        PointDraft libre = new PointDraft(null, null, n("1"), false);
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Temperatura",
                exactitud(libre, libre, valor("37", "0.5")),
                new TestDraft(CalibrationShape.REPETIBILIDAD, 10, null, List.of(libre))));

        CalibrationTemplate leida = adapter.findByType(tipo);

        assertThat(leida.getParametros()).isEqualTo(guardada.getParametros());
        List<CalibrationPoint> exactitud = leida.getParametros().getFirst().pruebas().getFirst().puntos();
        assertThat(exactitud).extracting(CalibrationPoint::orden).containsExactly(1, 2, 3);
        assertThat(exactitud.get(0).valor()).isNull();
        assertThat(exactitud.get(1).valor()).isNull();
        assertThat(exactitud.get(2).valor()).isEqualByComparingTo("37");
        assertThat(jdbcTemplate.queryForObject(
                        """
                        SELECT count(*) FROM punto_calibracion pu
                        JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                        JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                        WHERE pa.k_id_tipo_equipo = ? AND pu.d_valor IS NULL AND pu.n_posicion IS NULL
                        """, Integer.class, tipo))
                .isEqualTo(3);

        declarar(tipo, METODO, comoEstaba(leida.getParametros().getFirst()));

        assertThat(adapter.findByType(tipo).getParametros()).isEqualTo(guardada.getParametros());
        assertThat(puntosDelTipo(true)).isEqualTo(4);
        assertThat(puntosDelTipo(false)).isZero();
    }

    @Test
    @DisplayName("lo que se conserva conserva su fila: las mismas llaves, sin filas nuevas ni retiradas")
    void conservaLasFilas() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        declarar(tipo, "Otro método", comoEstaba(guardada.getParametros().getFirst()));

        assertThat(adapter.findByType(tipo).getParametros()).isEqualTo(guardada.getParametros());
        assertThat(adapter.findByType(tipo).getMetodo()).isEqualTo("Otro método");
        assertThat(parametrosDelTipo(false)).isZero();
        assertThat(pruebasDelTipo(false)).isZero();
        assertThat(puntosDelTipo(false)).isZero();
    }

    @Test
    @DisplayName("un punto cambiado se retira y nace otro, y el retirado se queda en la base")
    void puntoCambiado() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID antes = guardada.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();

        CalibrationTemplate despues = declarar(tipo, METODO,
                parametro(guardada.getParametros().getFirst().id(), "Masa", exactitud(valor("1", "2"))));

        UUID ahora = despues.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();
        assertThat(ahora).isNotEqualTo(antes);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_estado_activo FROM punto_calibracion WHERE k_id_punto_calibracion = ?",
                        Boolean.class, antes))
                .isFalse();
        assertThat(puntosDelTipo(true)).isEqualTo(1);
    }

    @Test
    @DisplayName("dos parámetros intercambian de lugar en un guardado, sin chocar con el orden ni con el nombre")
    void permutarParametros() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))),
                parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter masa = guardada.getParametros().get(0);
        CalibrationParameter volumen = guardada.getParametros().get(1);

        CalibrationTemplate despues = declarar(tipo, METODO, comoEstaba(volumen), comoEstaba(masa));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::id)
                .containsExactly(volumen.id(), masa.id());
        assertThat(despues.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
    }

    @Test
    @DisplayName("dos parámetros intercambian el nombre con sus identificadores")
    void intercambiarNombres() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa"), parametro(null, "Volumen"));
        UUID primero = guardada.getParametros().get(0).id();
        UUID segundo = guardada.getParametros().get(1).id();

        CalibrationTemplate despues = declarar(tipo, METODO, parametro(primero, "Volumen"), parametro(segundo, "Masa"));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::nombre)
                .containsExactly("Volumen", "Masa");
    }

    @Test
    @DisplayName("un punto nuevo al principio corre el orden de los demás sin chocar")
    void puntoAlPrincipio() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                parametro(null, "Masa", exactitud(valor("100", "1"), valor("200", "1"))));
        CalibrationParameter masa = guardada.getParametros().getFirst();
        List<CalibrationPoint> antes = masa.pruebas().getFirst().puntos();

        CalibrationTemplate despues = declarar(tipo, METODO, parametro(masa.id(), "Masa",
                exactitud(valor("50", "1"), valor("100", "1"), valor("200", "1"))));

        List<CalibrationPoint> puntos = despues.getParametros().getFirst().pruebas().getFirst().puntos();
        assertThat(puntos).extracting(CalibrationPoint::orden).containsExactly(1, 2, 3);
        assertThat(puntos.get(1).id()).isEqualTo(antes.get(0).id());
        assertThat(puntos.get(2).id()).isEqualTo(antes.get(1).id());
    }

    @Test
    @DisplayName("dos posiciones intercambian de lugar sin chocar con el orden")
    void intercambiarPosiciones() {
        TestDraft antes = new TestDraft(CalibrationShape.POSICIONES, null, n("1"),
                List.of(posicion("Centro"), new PointDraft(null, "Borde", n("0.2"), false)));
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", antes));
        CalibrationParameter masa = guardada.getParametros().getFirst();

        CalibrationTemplate despues = declarar(tipo, METODO, parametro(masa.id(), "Masa",
                new TestDraft(CalibrationShape.POSICIONES, null, n("1"),
                        List.of(new PointDraft(null, "Borde", n("0.2"), false), posicion("Centro")))));

        List<CalibrationPoint> puntos = despues.getParametros().getFirst().pruebas().getFirst().puntos();
        assertThat(puntos).extracting(CalibrationPoint::posicion).containsExactly("Borde", "Centro");
        assertThat(puntos.get(0).id()).isEqualTo(masa.pruebas().getFirst().puntos().get(1).id());
    }

    @Test
    @DisplayName("un parámetro se sustituye por otro con el mismo nombre y orden en un solo guardado")
    void sustituirConElMismoNombre() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID viejo = guardada.getParametros().getFirst().id();

        CalibrationTemplate despues = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(despues.getParametros().getFirst().id()).isNotEqualTo(viejo);
        assertThat(parametrosDelTipo(true)).isEqualTo(1);
        assertThat(parametrosDelTipo(false)).isEqualTo(1);
        assertThat(puntosDelTipo(false)).isEqualTo(1);
    }

    @Test
    @DisplayName("una prueba de otra forma sustituye a la anterior, y la anterior se retira con sus puntos")
    void sustituirLaForma() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Volumen",
                new TestDraft(CalibrationShape.REPETIBILIDAD, 5, null, List.of(valor("1", "1")))));

        declarar(tipo, METODO, parametro(guardada.getParametros().getFirst().id(), "Volumen",
                exactitud(valor("1", "1"))));

        assertThat(pruebasDelTipo(false)).isEqualTo(1);
        assertThat(puntosDelTipo(false)).isEqualTo(1);
        assertThat(puntosDelTipo(true)).isEqualTo(1);
        assertThat(adapter.findByType(tipo).getParametros().getFirst().pruebas().getFirst().forma())
                .isEqualTo(CalibrationShape.EXACTITUD);
    }

    @Test
    @DisplayName("retirar la plantilla retira todo, deja la cabecera y se lee vacía")
    void retirar() {
        declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        CalibrationTemplate retirada = declarar(tipo, METODO);

        assertThat(retirada.declarada()).isFalse();
        assertThat(retirada.getMetodo()).isNull();
        assertThat(adapter.findByType(tipo).declarada()).isFalse();
        assertThat(parametrosDelTipo(true)).isZero();
        assertThat(pruebasDelTipo(true)).isZero();
        assertThat(puntosDelTipo(true)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM plantilla_calibracion WHERE k_id_tipo_equipo = ?", Integer.class, tipo))
                .isEqualTo(1);
    }

    private UUID otraUnidad() {
        return jdbcTemplate.queryForObject(
                "SELECT k_id_unidad_medida FROM unidad_medida WHERE k_id_unidad_medida <> ? LIMIT 1",
                UUID.class, unidad);
    }

    private UUID unPatronAdmitidoEn(UUID parametro) {
        UUID patron = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                        + " f_vencimiento_certificado) VALUES (?, 'Patrón', ?, 'C-1', ?)",
                patron, "S-" + System.nanoTime(), LocalDate.of(2030, 1, 1));
        jdbcTemplate.update(
                "INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)"
                        + " VALUES (?, ?)", parametro, patron);

        return patron;
    }

    private int patronesAdmitidos(UUID parametro) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM patron_parametro_calibracion WHERE k_id_parametro_calibracion = ?",
                Integer.class, parametro);
    }

    @Test
    @DisplayName("con otra unidad el parámetro retira sus pruebas y puntos y estrena otros; los patrones los vacía el servicio")
    void otraUnidadEnLaBase() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))), parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter masa = guardada.getParametros().get(0);
        CalibrationParameter volumen = guardada.getParametros().get(1);
        unPatronAdmitidoEn(masa.id());
        unPatronAdmitidoEn(volumen.id());
        UUID viejoPunto = masa.pruebas().getFirst().puntos().getFirst().id();
        UUID unidadNueva = otraUnidad();

        CalibrationTemplate plantilla = adapter.findByType(tipo);
        plantilla.declare(METODO, List.of(
                new ParameterDraft(masa.id(), "Masa", unidadNueva, false, comoEstaba(masa).pruebas()),
                comoEstaba(volumen)));
        adapter.save(plantilla);

        assertThat(patronesAdmitidos(volumen.id())).isEqualTo(1);
        CalibrationParameter despues = adapter.findByType(tipo).getParametros().get(0);
        assertThat(despues.id()).isEqualTo(masa.id());
        assertThat(despues.idUnidad()).isEqualTo(unidadNueva);
        assertThat(despues.pruebas().getFirst().puntos().getFirst().id()).isNotEqualTo(viejoPunto);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_estado_activo FROM punto_calibracion WHERE k_id_punto_calibracion = ?",
                        Boolean.class, viejoPunto))
                .isFalse();
    }

    @Test
    @DisplayName("guardar con la misma unidad conserva los patrones admitidos")
    void mismaUnidadEnLaBase() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID masa = guardada.getParametros().getFirst().id();
        unPatronAdmitidoEn(masa);

        declarar(tipo, "Otro método", comoEstaba(guardada.getParametros().getFirst()));

        assertThat(patronesAdmitidos(masa)).isEqualTo(1);
    }

    @Test
    @DisplayName("retirar la que no existe no crea nada")
    void retirarLaQueNoExiste() {
        declarar(tipo, METODO);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM plantilla_calibracion WHERE k_id_tipo_equipo = ?", Integer.class, tipo))
                .isZero();
    }

    @Test
    @DisplayName("tras retirarla se puede declarar otra con los mismos nombres y órdenes")
    void declararTrasRetirar() {
        declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        declarar(tipo, METODO);

        CalibrationTemplate otra = declarar(tipo, "Nuevo método", parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(otra.getMetodo()).isEqualTo("Nuevo método");
        assertThat(otra.getParametros()).singleElement().extracting(CalibrationParameter::nombre).isEqualTo("Masa");
    }

    @Test
    @DisplayName("lo de un tipo no toca lo de otro, ni los nombres ni los órdenes que comparten")
    void tiposAparte() {
        UUID otro = unTipoNuevo();
        CalibrationTemplate deOtro = declarar(otro, "Otro", parametro(null, "Masa", exactitud(valor("1", "1"))));

        declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        declarar(tipo, METODO);

        assertThat(adapter.findByType(otro).getParametros()).isEqualTo(deOtro.getParametros());
    }

    @Test
    @DisplayName("los extremos de numeric(14, 6) vuelven tal cual: el mayor, el menor y un negativo, en valor, error y carga")
    void extremosDeLaEscala() {
        declarar(tipo, METODO, new ParameterDraft(null, "Masa", unidad, false, List.of(
                exactitud(valor("99999999.999999", "99999999.999999"), valor("-99999999.999999", "0.000001")),
                new TestDraft(CalibrationShape.POSICIONES, null, n("99999999.999999"),
                        List.of(posicion("Centro"), posicion("Borde"))))));

        CalibrationParameter masa = adapter.findByType(tipo).getParametros().getFirst();

        List<CalibrationPoint> exactitud = masa.pruebas().get(0).puntos();
        assertThat(exactitud.get(0).valor()).isEqualByComparingTo("99999999.999999");
        assertThat(exactitud.get(0).emp()).isEqualByComparingTo("99999999.999999");
        assertThat(exactitud.get(1).valor()).isEqualByComparingTo("-99999999.999999");
        assertThat(exactitud.get(1).emp()).isEqualByComparingTo("0.000001");
        assertThat(masa.pruebas().get(1).carga()).isEqualByComparingTo("99999999.999999");
    }

    @Test
    @DisplayName("los bordes de las pruebas viajan por la base: repetibilidad de 2 y de 30, y posiciones con exactamente dos")
    void bordesDeLasPruebas() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                parametro(null, "Dos lecturas", new TestDraft(CalibrationShape.REPETIBILIDAD, 2, null,
                        List.of(valor("1", "1")))),
                parametro(null, "Treinta lecturas", new TestDraft(CalibrationShape.REPETIBILIDAD, 30, null,
                        List.of(valor("1", "1")))),
                parametro(null, "Dos posiciones", new TestDraft(CalibrationShape.POSICIONES, null, n("1"),
                        List.of(posicion("Centro"), posicion("Borde")))));

        CalibrationTemplate leida = adapter.findByType(tipo);

        assertThat(leida.getParametros()).isEqualTo(guardada.getParametros());
        assertThat(leida.getParametros().get(0).pruebas().getFirst().repeticiones()).isEqualTo(2);
        assertThat(leida.getParametros().get(1).pruebas().getFirst().repeticiones()).isEqualTo(30);
        assertThat(leida.getParametros().get(2).pruebas().getFirst().puntos()).hasSize(2);
    }

    @Test
    @DisplayName("marcar un error como interpolado es un punto cambiado: el de antes se retira y nace otro")
    void marcarInterpolado() {
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID antes = guardada.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();

        CalibrationTemplate despues = declarar(tipo, METODO, parametro(guardada.getParametros().getFirst().id(), "Masa",
                exactitud(new PointDraft(n("1"), null, n("1"), true))));

        CalibrationPoint ahora = despues.getParametros().getFirst().pruebas().getFirst().puntos().getFirst();
        assertThat(ahora.id()).isNotEqualTo(antes);
        assertThat(ahora.empInterpolado()).isTrue();
        assertThat(puntosDelTipo(false)).isEqualTo(1);
        assertThat(puntosDelTipo(true)).isEqualTo(1);
    }

    @Test
    @DisplayName("renombrar y cambiar la unidad de un parámetro conserva su fila, y su nombre viejo queda libre")
    void renombrarYCambiarLaUnidad() {
        UUID otraUnidad = jdbcTemplate.queryForObject(
                "SELECT k_id_unidad_medida FROM unidad_medida WHERE k_id_unidad_medida <> ? LIMIT 1", UUID.class, unidad);
        CalibrationTemplate guardada = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID id = guardada.getParametros().getFirst().id();

        CalibrationTemplate despues = declarar(tipo, METODO, new ParameterDraft(id, "Peso", otraUnidad, false,
                List.of(exactitud(valor("1", "1")))));
        declarar(tipo, METODO, comoEstaba(despues.getParametros().getFirst()),
                parametro(null, "Masa", exactitud(valor("1", "1"))));

        CalibrationParameter peso = adapter.findByType(tipo).getParametros().getFirst();
        assertThat(peso.id()).isEqualTo(id);
        assertThat(peso.nombre()).isEqualTo("Peso");
        assertThat(peso.idUnidad()).isEqualTo(otraUnidad);
        assertThat(adapter.findByType(tipo).getParametros()).extracting(CalibrationParameter::nombre)
                .containsExactly("Peso", "Masa");
        assertThat(parametrosDelTipo(false)).isZero();
    }

    @Test
    @DisplayName("se conserva uno, otro se retira y nace uno con el nombre y el orden que el retirado tenía")
    void nombreYOrdenDelRetirado() {
        CalibrationTemplate guardada = declarar(tipo, METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))),
                parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter volumen = guardada.getParametros().get(1);

        // Volumen sube al primer lugar, Masa sale y un Masa nuevo ocupa el segundo.
        CalibrationTemplate despues = declarar(tipo, METODO, comoEstaba(volumen),
                parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::nombre).containsExactly("Volumen", "Masa");
        assertThat(despues.getParametros().get(0).id()).isEqualTo(volumen.id());
        assertThat(despues.getParametros().get(1).id()).isNotEqualTo(guardada.getParametros().get(0).id());
        assertThat(parametrosDelTipo(false)).isEqualTo(1);
    }

    @Test
    @DisplayName("tras retirar la plantilla, el identificador de un parámetro retirado ya no existe para declararla")
    void identificadorRetiradoTrasRetirar() {
        UUID retirado = declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))))
                .getParametros().getFirst().id();
        declarar(tipo, METODO);
        CalibrationTemplate vacia = adapter.findByType(tipo);

        assertThatThrownBy(() -> vacia.declare(METODO, List.of(parametro(retirado, "Masa"))))
                .isInstanceOf(CalibrationParameterNotFoundException.class);
    }

    @Test
    @DisplayName("retirar y declarar dos veces seguidas deja una sola fila vigente y las retiradas se acumulan")
    void retirarYDeclararVariasVeces() {
        for (int i = 0; i < 3; i++) {
            declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
            declarar(tipo, METODO);
        }
        declarar(tipo, METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(parametrosDelTipo(true)).isEqualTo(1);
        assertThat(parametrosDelTipo(false)).isEqualTo(3);
        assertThat(adapter.findByType(tipo).getParametros()).singleElement()
                .extracting(CalibrationParameter::nombre).isEqualTo("Masa");
    }
}
