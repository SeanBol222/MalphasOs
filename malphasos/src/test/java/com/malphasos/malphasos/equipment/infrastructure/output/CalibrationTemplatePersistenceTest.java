package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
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
 * La calibración contra PostgreSQL real (V70; compartida desde V75): ida y vuelta, el orden de escritura y los
 * tipos asociados. Cuatro índices únicos son parciales y no se pueden diferir, así que reordenar, intercambiar
 * nombres o sustituir una fila por otra en el mismo guardado es lo que se prueba aquí y no en el dominio. Y la
 * asociación lleva el tipo como llave: mover un tipo de una calibración a otra es un upsert.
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
    /** La calibración de la prueba: nace con el primer {@link #declarar}. */
    private UUID calibracion;

    @BeforeEach
    void unTipo() {
        tipo = unTipoNuevo();
        unidad = jdbcTemplate.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 1", UUID.class);
        calibracion = null;
    }

    private static String unNombre() {
        return "Calibración " + System.nanoTime();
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

    /**
     * La primera vez crea la calibración de la prueba; después declara sobre lo que hay en la base y guarda, como
     * hace el servicio. La familia es la que admite lo pedido: de balanzas si lleva posiciones, de termometría si
     * no —donde caben varios parámetros con cualquier nombre—. Las unidades de la familia las comprueba el
     * servicio, no el almacén.
     */
    private CalibrationTemplate declarar(String metodo, ParameterDraft... parametros) {
        if (calibracion == null) {
            CalibrationTemplate creada = adapter.save(CalibrationTemplate.create(
                    unNombre(), familiaPara(parametros), metodo, List.of(parametros)));
            calibracion = creada.getId();

            return creada;
        }

        CalibrationTemplate plantilla = leer();
        plantilla.declare(plantilla.getNombre(), metodo, List.of(parametros));

        return adapter.save(plantilla);
    }

    private static CalibrationFamily familiaPara(ParameterDraft... parametros) {
        boolean conPosiciones = java.util.Arrays.stream(parametros)
                .flatMap(parametro -> parametro.pruebas().stream())
                .anyMatch(prueba -> prueba.forma() == CalibrationShape.POSICIONES);

        return conPosiciones ? CalibrationFamily.BALANZAS : CalibrationFamily.TERMOMETRIA;
    }

    /** Un parámetro con una repetibilidad de esas lecturas en un punto, guardado antes de los límites de su familia. */
    private CalibrationParameter repetibilidadDeAntes(String nombre, int orden, int repeticiones) {
        return new CalibrationParameter(UUID.randomUUID(), nombre, unidad, orden, false, List.of(
                new CalibrationTest(UUID.randomUUID(), CalibrationShape.REPETIBILIDAD, repeticiones, null, List.of(
                        new CalibrationPoint(UUID.randomUUID(), 1, n("1.000000"), null, n("1.000000"), false)))));
    }

    private CalibrationTemplate leer() {
        return adapter.findById(calibracion).orElseThrow();
    }

    /** Una calibración de termometría guardada aparte, con un parámetro y esos tipos. */
    private CalibrationTemplate otraCon(UUID... tipos) {
        CalibrationTemplate otra = CalibrationTemplate.create(unNombre(), CalibrationFamily.TERMOMETRIA, METODO,
                List.of(parametro(null, "Temperatura")));
        otra.assignTypes(List.of(tipos));
        adapter.save(otra);

        return adapter.saveAssociation(otra);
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

    private int parametrosDeLaCalibracion(boolean activos) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM parametro_calibracion WHERE k_id_plantilla_calibracion = ? AND b_estado_activo = ?",
                Integer.class, calibracion, activos);
    }

    private int pruebasDeLaCalibracion(boolean activas) {
        return jdbcTemplate.queryForObject(
                """
                SELECT count(*) FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pr.b_estado_activo = ?
                """, Integer.class, calibracion, activas);
    }

    private int puntosDeLaCalibracion(boolean activos) {
        return jdbcTemplate.queryForObject(
                """
                SELECT count(*) FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pu.b_estado_activo = ?
                """, Integer.class, calibracion, activos);
    }

    @Test
    @DisplayName("un tipo sin calibración no tiene ninguna, y una que no existe no se encuentra")
    void sinCalibracion() {
        assertThat(adapter.findByType(tipo)).isEmpty();
        assertThat(adapter.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("ida y vuelta de la cabecera: nombre, familia, estado y método, y la lee igual quien llega por el tipo")
    void cabecera() {
        CalibrationTemplate creada = CalibrationTemplate.create("Báscula de piso, 40 a 120 kg",
                CalibrationFamily.BALANZAS, METODO, List.of(parametro(null, "Masa")));
        creada.assignTypes(List.of(tipo));
        adapter.save(creada);
        adapter.saveAssociation(creada);

        CalibrationTemplate leida = adapter.findById(creada.getId()).orElseThrow();

        assertThat(leida.getNombre()).isEqualTo("Báscula de piso, 40 a 120 kg");
        assertThat(leida.getFamilia()).isEqualTo(CalibrationFamily.BALANZAS);
        assertThat(leida.isEstadoActivo()).isTrue();
        assertThat(leida.getMetodo()).isEqualTo(METODO);
        assertThat(leida.getTipos()).containsExactly(tipo);
        assertThat(leida.getParametros()).isEqualTo(creada.getParametros());
        assertThat(adapter.findByType(tipo)).hasValueSatisfying(
                porElTipo -> assertThat(porElTipo.getId()).isEqualTo(creada.getId()));
        assertThat(leida.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("los tipos se guardan como conjunto: los que salen se borran de la asociación y los que entran se"
            + " añaden")
    void tipos() {
        UUID segundo = unTipoNuevo();
        UUID tercero = unTipoNuevo();
        CalibrationTemplate plantilla = otraCon(tipo, segundo);

        plantilla.assignTypes(List.of(segundo, tercero));
        adapter.saveAssociation(plantilla);

        assertThat(adapter.findById(plantilla.getId()).orElseThrow().getTipos())
                .containsExactlyInAnyOrder(segundo, tercero);
        assertThat(adapter.findByType(tipo)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM tipo_equipo_calibracion WHERE k_id_plantilla_calibracion = ?",
                        Integer.class, plantilla.getId()))
                .isEqualTo(2);

        plantilla.assignTypes(List.of());
        adapter.saveAssociation(plantilla);
        assertThat(adapter.findById(plantilla.getId()).orElseThrow().getTipos()).isEmpty();
    }

    @Test
    @DisplayName("guardar una calibración con un tipo de otra lo mueve: el tipo es la llave de la asociación (E5)")
    void moverUnTipo() {
        UUID segundo = unTipoNuevo();
        CalibrationTemplate aquella = otraCon(tipo, segundo);

        CalibrationTemplate esta = otraCon(tipo);

        assertThat(adapter.findByType(tipo)).hasValueSatisfying(
                calibracionDelTipo -> assertThat(calibracionDelTipo.getId()).isEqualTo(esta.getId()));
        assertThat(adapter.findById(aquella.getId()).orElseThrow().getTipos()).containsExactly(segundo);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM tipo_equipo_calibracion WHERE k_id_tipo_equipo = ?", Integer.class, tipo))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("guardar parámetros desde una foto leída antes de una retirada no la reactiva ni le devuelve sus"
            + " tipos")
    void unaFotoViejaNoDeshaceLaRetirada() {
        CalibrationTemplate guardada = otraCon(tipo);
        CalibrationTemplate foto = adapter.findById(guardada.getId()).orElseThrow();
        CalibrationTemplate aRetirar = adapter.findById(guardada.getId()).orElseThrow();
        aRetirar.retire();
        adapter.saveAssociation(aRetirar);

        foto.declare(foto.getNombre(), "Otro método", List.of(comoEstaba(foto.getParametros().getFirst())));
        adapter.save(foto);

        CalibrationTemplate leida = adapter.findById(guardada.getId()).orElseThrow();
        assertThat(leida.isEstadoActivo()).isFalse();
        assertThat(leida.getTipos()).isEmpty();
        assertThat(leida.getMetodo()).isEqualTo("Otro método");
        assertThat(adapter.findByType(tipo)).isEmpty();
    }

    @Test
    @DisplayName("declarar parámetros no toca tipo_equipo_calibracion: un tipo que otra se llevó no vuelve")
    void declararNoTocaLosTipos() {
        CalibrationTemplate aquella = otraCon(tipo);
        CalibrationTemplate foto = adapter.findById(aquella.getId()).orElseThrow();
        CalibrationTemplate esta = otraCon(tipo);
        List<java.util.Map<String, Object>> antes = jdbcTemplate.queryForList(
                "SELECT * FROM tipo_equipo_calibracion ORDER BY k_id_tipo_equipo");

        foto.declare(foto.getNombre(), "Otro método", List.of(comoEstaba(foto.getParametros().getFirst())));
        adapter.save(foto);

        assertThat(jdbcTemplate.queryForList("SELECT * FROM tipo_equipo_calibracion ORDER BY k_id_tipo_equipo"))
                .isEqualTo(antes);
        assertThat(adapter.findByType(tipo)).hasValueSatisfying(
                calibracionDelTipo -> assertThat(calibracionDelTipo.getId()).isEqualTo(esta.getId()));
    }

    @Test
    @DisplayName("una calibración nueva nace vigente aunque el agregado llegue retirado: eso lo escribe la asociación")
    void nuevaNaceVigente() {
        CalibrationTemplate nueva = CalibrationTemplate.create(unNombre(), CalibrationFamily.TERMOMETRIA, METODO,
                List.of(parametro(null, "Temperatura")));
        nueva.retire();

        assertThat(adapter.save(nueva).isEstadoActivo()).isTrue();
    }

    @Test
    @DisplayName("de quién es cada tipo: los asociados con su calibración, los demás no salen")
    void duenas() {
        UUID sinCalibracion = unTipoNuevo();
        CalibrationTemplate aquella = otraCon(tipo);

        assertThat(adapter.ownersOf(List.of(tipo, sinCalibracion))).containsExactlyEntriesOf(
                java.util.Map.of(tipo, aquella.getId()));
        assertThat(adapter.ownersOf(List.of())).isEmpty();
    }

    @Test
    @DisplayName("leer bloqueando devuelve lo mismo que leer, y nada si no existe")
    void leerBloqueando() {
        CalibrationTemplate aquella = otraCon(tipo);

        assertThat(adapter.findByIdForUpdate(aquella.getId())).hasValueSatisfying(leida -> {
            assertThat(leida.getNombre()).isEqualTo(aquella.getNombre());
            assertThat(leida.getTipos()).containsExactly(tipo);
            assertThat(leida.getParametros()).isEqualTo(aquella.getParametros());
        });
        assertThat(adapter.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("las vigentes se listan; las retiradas no, y su nombre queda libre para otra")
    void vigentesYNombres() {
        String nombre = "Termometro de pared " + System.nanoTime();
        CalibrationTemplate vigente = adapter.save(CalibrationTemplate.create(nombre, CalibrationFamily.TERMOMETRIA,
                METODO, List.of(parametro(null, "Temperatura"))));
        CalibrationTemplate retirada = otraCon();
        retirada.retire();
        adapter.saveAssociation(retirada);

        assertThat(adapter.findAllActive()).extracting(CalibrationTemplate::getId)
                .contains(vigente.getId()).doesNotContain(retirada.getId());
        assertThat(adapter.findActiveIdByName("  " + nombre.toUpperCase() + " ")).contains(vigente.getId());
        assertThat(adapter.findActiveIdByName(retirada.getNombre())).isEmpty();

        vigente.retire();
        adapter.saveAssociation(vigente);
        CalibrationTemplate otra = adapter.save(CalibrationTemplate.create(nombre, CalibrationFamily.TERMOMETRIA,
                METODO, List.of(parametro(null, "Temperatura"))));
        assertThat(adapter.findActiveIdByName(nombre)).contains(otra.getId());
    }

    @Test
    @DisplayName("dos vigentes con el mismo nombre, sin mirar mayúsculas ni los bordes, chocan en la base, y el choque"
            + " sale como nombre tomado (409), no como un conflicto genérico")
    void nombreUnicoEnLaBase() {
        String nombre = "Bascula de piso " + System.nanoTime();
        adapter.save(CalibrationTemplate.create(nombre, CalibrationFamily.TERMOMETRIA, METODO,
                List.of(parametro(null, "Temperatura"))));

        assertThatThrownBy(() -> adapter.save(CalibrationTemplate.create(" " + nombre.toUpperCase() + " ",
                        CalibrationFamily.TERMOMETRIA, METODO, List.of(parametro(null, "Temperatura")))))
                .isInstanceOf(CalibrationTemplateNameTakenException.class)
                .hasMessageContaining(nombre.toUpperCase());
    }

    @Test
    @DisplayName("renombrar una vigente al nombre de otra choca en la base y sale como nombre tomado")
    void renombrarAlNombreDeOtra() {
        String nombre = "Gramera " + System.nanoTime();
        adapter.save(CalibrationTemplate.create(nombre, CalibrationFamily.TERMOMETRIA, METODO,
                List.of(parametro(null, "Temperatura"))));
        CalibrationTemplate otra = otraCon();

        otra.declare(nombre, METODO, List.of(comoEstaba(otra.getParametros().getFirst())));

        assertThatThrownBy(() -> adapter.save(otra)).isInstanceOf(CalibrationTemplateNameTakenException.class);
    }

    @Test
    @DisplayName("otra violación de integridad en la cabecera no se disfraza de nombre tomado")
    void otraViolacionNoSeTraduce() {
        CalibrationTemplate sinNombre = CalibrationTemplate.rehydrate(UUID.randomUUID(), " ",
                CalibrationFamily.TERMOMETRIA, true, METODO, List.of(), List.of());

        assertThatThrownBy(() -> adapter.save(sinNombre))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .isNotInstanceOf(CalibrationTemplateNameTakenException.class);
    }

    @Test
    @DisplayName("ida y vuelta de las tres formas, con carga, posiciones, la marca de interpolado y cuatro decimales")
    void idaYVuelta() {
        CalibrationTemplate guardada = declarar(METODO,
                new ParameterDraft(null, "Masa", unidad, true, List.of(
                        new TestDraft(CalibrationShape.REPETIBILIDAD, 10, null,
                                List.of(new PointDraft(n("100"), null, n("0.0005"), true))),
                        new TestDraft(CalibrationShape.POSICIONES, null, n("50.5"),
                                List.of(posicion("Centro"), posicion("Esquina"))),
                        exactitud(valor("0.0001", "0.0002"), valor("200", "0.5")))));

        CalibrationTemplate leida = leer();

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
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Temperatura",
                exactitud(libre, libre, valor("37", "0.5")),
                new TestDraft(CalibrationShape.REPETIBILIDAD, 10, null, List.of(libre))));

        CalibrationTemplate leida = leer();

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
                        WHERE pa.k_id_plantilla_calibracion = ? AND pu.d_valor IS NULL AND pu.n_posicion IS NULL
                        """, Integer.class, calibracion))
                .isEqualTo(3);

        declarar(METODO, comoEstaba(leida.getParametros().getFirst()));

        assertThat(leer().getParametros()).isEqualTo(guardada.getParametros());
        assertThat(puntosDeLaCalibracion(true)).isEqualTo(4);
        assertThat(puntosDeLaCalibracion(false)).isZero();
    }

    @Test
    @DisplayName("lo que se conserva conserva su fila: las mismas llaves, sin filas nuevas ni retiradas")
    void conservaLasFilas() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        declarar("Otro método", comoEstaba(guardada.getParametros().getFirst()));

        assertThat(leer().getParametros()).isEqualTo(guardada.getParametros());
        assertThat(leer().getMetodo()).isEqualTo("Otro método");
        assertThat(parametrosDeLaCalibracion(false)).isZero();
        assertThat(pruebasDeLaCalibracion(false)).isZero();
        assertThat(puntosDeLaCalibracion(false)).isZero();
    }

    @Test
    @DisplayName("un punto cambiado se retira y nace otro, y el retirado se queda en la base")
    void puntoCambiado() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID antes = guardada.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();

        CalibrationTemplate despues = declarar(METODO,
                parametro(guardada.getParametros().getFirst().id(), "Masa", exactitud(valor("1", "2"))));

        UUID ahora = despues.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();
        assertThat(ahora).isNotEqualTo(antes);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_estado_activo FROM punto_calibracion WHERE k_id_punto_calibracion = ?",
                        Boolean.class, antes))
                .isFalse();
        assertThat(puntosDeLaCalibracion(true)).isEqualTo(1);
    }

    @Test
    @DisplayName("dos parámetros intercambian de lugar en un guardado, sin chocar con el orden ni con el nombre")
    void permutarParametros() {
        CalibrationTemplate guardada = declarar(METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))),
                parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter masa = guardada.getParametros().get(0);
        CalibrationParameter volumen = guardada.getParametros().get(1);

        CalibrationTemplate despues = declarar(METODO, comoEstaba(volumen), comoEstaba(masa));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::id)
                .containsExactly(volumen.id(), masa.id());
        assertThat(despues.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
    }

    @Test
    @DisplayName("dos parámetros intercambian el nombre con sus identificadores")
    void intercambiarNombres() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa"), parametro(null, "Volumen"));
        UUID primero = guardada.getParametros().get(0).id();
        UUID segundo = guardada.getParametros().get(1).id();

        CalibrationTemplate despues = declarar(METODO, parametro(primero, "Volumen"), parametro(segundo, "Masa"));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::nombre)
                .containsExactly("Volumen", "Masa");
    }

    @Test
    @DisplayName("un punto nuevo al principio corre el orden de los demás sin chocar")
    void puntoAlPrincipio() {
        CalibrationTemplate guardada = declarar(METODO,
                parametro(null, "Masa", exactitud(valor("100", "1"), valor("200", "1"))));
        CalibrationParameter masa = guardada.getParametros().getFirst();
        List<CalibrationPoint> antes = masa.pruebas().getFirst().puntos();

        CalibrationTemplate despues = declarar(METODO, parametro(masa.id(), "Masa",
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
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", antes));
        CalibrationParameter masa = guardada.getParametros().getFirst();

        CalibrationTemplate despues = declarar(METODO, parametro(masa.id(), "Masa",
                new TestDraft(CalibrationShape.POSICIONES, null, n("1"),
                        List.of(new PointDraft(null, "Borde", n("0.2"), false), posicion("Centro")))));

        List<CalibrationPoint> puntos = despues.getParametros().getFirst().pruebas().getFirst().puntos();
        assertThat(puntos).extracting(CalibrationPoint::posicion).containsExactly("Borde", "Centro");
        assertThat(puntos.get(0).id()).isEqualTo(masa.pruebas().getFirst().puntos().get(1).id());
    }

    @Test
    @DisplayName("un parámetro se sustituye por otro con el mismo nombre y orden en un solo guardado")
    void sustituirConElMismoNombre() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID viejo = guardada.getParametros().getFirst().id();

        CalibrationTemplate despues = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(despues.getParametros().getFirst().id()).isNotEqualTo(viejo);
        assertThat(parametrosDeLaCalibracion(true)).isEqualTo(1);
        assertThat(parametrosDeLaCalibracion(false)).isEqualTo(1);
        assertThat(puntosDeLaCalibracion(false)).isEqualTo(1);
    }

    @Test
    @DisplayName("una prueba de otra forma sustituye a la anterior, y la anterior se retira con sus puntos")
    void sustituirLaForma() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Volumen",
                new TestDraft(CalibrationShape.REPETIBILIDAD, 5, null, List.of(valor("1", "1")))));

        declarar(METODO, parametro(guardada.getParametros().getFirst().id(), "Volumen",
                exactitud(valor("1", "1"))));

        assertThat(pruebasDeLaCalibracion(false)).isEqualTo(1);
        assertThat(puntosDeLaCalibracion(false)).isEqualTo(1);
        assertThat(puntosDeLaCalibracion(true)).isEqualTo(1);
        assertThat(leer().getParametros().getFirst().pruebas().getFirst().forma())
                .isEqualTo(CalibrationShape.EXACTITUD);
    }

    @Test
    @DisplayName("retirarla deja la cabecera retirada, conserva sus parámetros y quita sus tipos: el tipo deja de"
            + " calibrarse")
    void retirar() {
        declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        CalibrationTemplate plantilla = leer();
        plantilla.assignTypes(List.of(tipo));
        adapter.saveAssociation(plantilla);
        List<CalibrationParameter> parametros = leer().getParametros();

        plantilla.retire();
        adapter.saveAssociation(plantilla);

        CalibrationTemplate retirada = leer();
        assertThat(retirada.isEstadoActivo()).isFalse();
        assertThat(retirada.declarada()).isFalse();
        assertThat(retirada.getTipos()).isEmpty();
        assertThat(retirada.getParametros()).isEqualTo(parametros);
        assertThat(adapter.findByType(tipo)).isEmpty();
        assertThat(parametrosDeLaCalibracion(true)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_estado_activo FROM plantilla_calibracion WHERE k_id_plantilla_calibracion = ?",
                        Boolean.class, calibracion))
                .isFalse();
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
        CalibrationTemplate guardada = declarar(METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))), parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter masa = guardada.getParametros().get(0);
        CalibrationParameter volumen = guardada.getParametros().get(1);
        unPatronAdmitidoEn(masa.id());
        unPatronAdmitidoEn(volumen.id());
        UUID viejoPunto = masa.pruebas().getFirst().puntos().getFirst().id();
        UUID unidadNueva = otraUnidad();

        CalibrationTemplate plantilla = leer();
        plantilla.declare(plantilla.getNombre(), METODO, List.of(
                new ParameterDraft(masa.id(), "Masa", unidadNueva, false, comoEstaba(masa).pruebas()),
                comoEstaba(volumen)));
        adapter.save(plantilla);

        assertThat(patronesAdmitidos(volumen.id())).isEqualTo(1);
        CalibrationParameter despues = leer().getParametros().get(0);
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
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID masa = guardada.getParametros().getFirst().id();
        unPatronAdmitidoEn(masa);

        declarar("Otro método", comoEstaba(guardada.getParametros().getFirst()));

        assertThat(patronesAdmitidos(masa)).isEqualTo(1);
    }

    @Test
    @DisplayName("lo de una calibración no toca lo de otra, ni los nombres ni los órdenes que comparten")
    void calibracionesAparte() {
        CalibrationTemplate otra = adapter.save(CalibrationTemplate.create(unNombre(), CalibrationFamily.TERMOMETRIA,
                "Otro", List.of(parametro(null, "Masa", exactitud(valor("1", "1"))))));

        declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(adapter.findById(otra.getId()).orElseThrow().getParametros()).isEqualTo(otra.getParametros());
    }

    @Test
    @DisplayName("los extremos de numeric(14, 6) vuelven tal cual: el mayor, el menor y un negativo, en valor, error y carga")
    void extremosDeLaEscala() {
        declarar(METODO, new ParameterDraft(null, "Masa", unidad, false, List.of(
                exactitud(valor("99999999.999999", "99999999.999999"), valor("-99999999.999999", "0.000001")),
                new TestDraft(CalibrationShape.POSICIONES, null, n("99999999.999999"),
                        List.of(posicion("Centro"), posicion("Borde"))))));

        CalibrationParameter masa = leer().getParametros().getFirst();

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
        // Ninguna familia declara ya 2 ni 30 lecturas (2026-12-15): una calibración de termometría guardada antes de
        // sus límites sí las tiene, y la base las sigue guardando y leyendo.
        CalibrationTemplate guardada = adapter.save(CalibrationTemplate.rehydrate(UUID.randomUUID(), unNombre(),
                CalibrationFamily.TERMOMETRIA, true, METODO, List.of(
                        repetibilidadDeAntes("Dos lecturas", 1, 2), repetibilidadDeAntes("Treinta lecturas", 2, 30)),
                List.of()));
        calibracion = guardada.getId();
        CalibrationTemplate balanza = adapter.save(CalibrationTemplate.create(unNombre(), CalibrationFamily.BALANZAS,
                METODO, List.of(parametro(null, "Masa", new TestDraft(CalibrationShape.POSICIONES, null, n("1"),
                        List.of(posicion("Centro"), posicion("Borde")))))));

        CalibrationTemplate leida = leer();

        assertThat(leida.getParametros()).isEqualTo(guardada.getParametros());
        assertThat(leida.getParametros().get(0).pruebas().getFirst().repeticiones()).isEqualTo(2);
        assertThat(leida.getParametros().get(1).pruebas().getFirst().repeticiones()).isEqualTo(30);
        assertThat(adapter.findById(balanza.getId()).orElseThrow().getParametros().getFirst().pruebas().getFirst()
                .puntos()).hasSize(2);
    }

    @Test
    @DisplayName("marcar un error como interpolado es un punto cambiado: el de antes se retira y nace otro")
    void marcarInterpolado() {
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID antes = guardada.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();

        CalibrationTemplate despues = declarar(METODO, parametro(guardada.getParametros().getFirst().id(), "Masa",
                exactitud(new PointDraft(n("1"), null, n("1"), true))));

        CalibrationPoint ahora = despues.getParametros().getFirst().pruebas().getFirst().puntos().getFirst();
        assertThat(ahora.id()).isNotEqualTo(antes);
        assertThat(ahora.empInterpolado()).isTrue();
        assertThat(puntosDeLaCalibracion(false)).isEqualTo(1);
        assertThat(puntosDeLaCalibracion(true)).isEqualTo(1);
    }

    @Test
    @DisplayName("renombrar y cambiar la unidad de un parámetro conserva su fila, y su nombre viejo queda libre")
    void renombrarYCambiarLaUnidad() {
        UUID otraUnidad = jdbcTemplate.queryForObject(
                "SELECT k_id_unidad_medida FROM unidad_medida WHERE k_id_unidad_medida <> ? LIMIT 1", UUID.class, unidad);
        CalibrationTemplate guardada = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        UUID id = guardada.getParametros().getFirst().id();

        CalibrationTemplate despues = declarar(METODO, new ParameterDraft(id, "Peso", otraUnidad, false,
                List.of(exactitud(valor("1", "1")))));
        declarar(METODO, comoEstaba(despues.getParametros().getFirst()),
                parametro(null, "Masa", exactitud(valor("1", "1"))));

        CalibrationParameter peso = leer().getParametros().getFirst();
        assertThat(peso.id()).isEqualTo(id);
        assertThat(peso.nombre()).isEqualTo("Peso");
        assertThat(peso.idUnidad()).isEqualTo(otraUnidad);
        assertThat(leer().getParametros()).extracting(CalibrationParameter::nombre)
                .containsExactly("Peso", "Masa");
        assertThat(parametrosDeLaCalibracion(false)).isZero();
    }

    @Test
    @DisplayName("se conserva uno, otro se retira y nace uno con el nombre y el orden que el retirado tenía")
    void nombreYOrdenDelRetirado() {
        CalibrationTemplate guardada = declarar(METODO,
                parametro(null, "Masa", exactitud(valor("1", "1"))),
                parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationParameter volumen = guardada.getParametros().get(1);

        // Volumen sube al primer lugar, Masa sale y un Masa nuevo ocupa el segundo.
        CalibrationTemplate despues = declarar(METODO, comoEstaba(volumen),
                parametro(null, "Masa", exactitud(valor("1", "1"))));

        assertThat(despues.getParametros()).extracting(CalibrationParameter::nombre).containsExactly("Volumen", "Masa");
        assertThat(despues.getParametros().get(0).id()).isEqualTo(volumen.id());
        assertThat(despues.getParametros().get(1).id()).isNotEqualTo(guardada.getParametros().get(0).id());
        assertThat(parametrosDeLaCalibracion(false)).isEqualTo(1);
    }

    @Test
    @DisplayName("el identificador de un parámetro que salió ya no existe para declararla")
    void identificadorRetirado() {
        UUID retirado = declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))))
                .getParametros().getFirst().id();
        declarar(METODO, parametro(null, "Volumen", exactitud(valor("1", "1"))));
        CalibrationTemplate leida = leer();

        assertThatThrownBy(() -> leida.declare(leida.getNombre(), METODO, List.of(parametro(retirado, "Masa"))))
                .isInstanceOf(CalibrationParameterNotFoundException.class);
    }

    @Test
    @DisplayName("sustituir un parámetro varias veces seguidas deja una sola fila vigente y las retiradas se acumulan")
    void sustituirVariasVeces() {
        for (int i = 0; i < 4; i++) {
            declarar(METODO, parametro(null, "Masa", exactitud(valor("1", "1"))));
        }

        assertThat(parametrosDeLaCalibracion(true)).isEqualTo(1);
        assertThat(parametrosDeLaCalibracion(false)).isEqualTo(3);
        assertThat(leer().getParametros()).singleElement()
                .extracting(CalibrationParameter::nombre).isEqualTo("Masa");
    }
}
