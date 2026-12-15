package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda las calibraciones del catálogo con SQL y no con JPA, por la misma razón que los
 * protocolos de un tipo: el orden. Cuatro de sus índices únicos son <b>parciales</b>, y PostgreSQL no deja
 * declarar diferido un índice parcial. Con entidades, Hibernate vacía los {@code INSERT} antes que los
 * {@code UPDATE}, y retirar una fila para insertar su sustituta, o permutar dos órdenes, choca a mitad de
 * camino.
 *
 * <p>Así que se guarda en un orden fijo dentro de una transacción:
 *
 * <ol>
 *   <li>Se retira todo lo vigente que la plantilla ya no nombra —que libera sus nombres, órdenes y
 *       posiciones— y, con ello, lo que cuelga de ello.
 *   <li>Se aparta lo que se conserva: su orden sube un millón y, en un parámetro, su nombre pasa a ser su
 *       identificador, de modo que dos parámetros pueden intercambiar el nombre y el orden sin tropezar en
 *       el camino. De un punto no hace falta apartar la posición: un punto conserva su identificador solo si
 *       es idéntico, así que su posición no cambia nunca. El {@code CHECK} de orden pide que sea al menos 1,
 *       y un millón lo cumple.
 *   <li>Se escribe cada nivel con su valor final, el padre antes que el hijo.
 * </ol>
 *
 * <p>Nada se borra: lo que sale de la plantilla queda retirado, porque un borrador abierto puede citarlo.
 * Retirar la calibración (V75) marca su cabecera y deja sus parámetros como estaban, que se siguen leyendo.
 *
 * <p><b>Dos escrituras aparte (V75).</b> {@link #save} escribe el nombre, el método y los parámetros, y nunca si
 * la calibración está vigente ni sus tipos; {@link #saveAssociation} escribe solo eso. Así un {@code PATCH} de
 * parámetros que corre a la vez que un {@code DELETE} no reactiva la calibración ni le devuelve sus tipos, y no
 * devuelve a una calibración un tipo que otra petición acaba de llevarse a otra.
 *
 * <p><b>Los tipos (V75) van en {@code tipo_equipo_calibracion}, con el tipo como llave</b>, y se escriben con un
 * {@code INSERT … ON CONFLICT (k_id_tipo_equipo) DO UPDATE} y un {@code DELETE} de los que salen: mover un tipo de
 * una calibración a otra es cambiarle la fila de dueño, sin la trampa de Hibernate —que vaciaría el {@code INSERT}
 * de la nueva antes que el {@code DELETE} de la vieja, y chocaría contra la llave—.
 */
@Component
@RequiredArgsConstructor
public class CalibrationTemplatePersistenceAdapter implements CalibrationTemplatePersistencePort {

    /** Lo que se suma al orden de lo que se conserva mientras se reescribe: por encima de cualquier orden real. */
    private static final int DESPLAZAMIENTO = 1_000_000;

    /** El índice que impide dos vigentes con el mismo nombre (V75). */
    private static final String INDICE_DEL_NOMBRE = "UQ_plantilla_calibracion_nombre";

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public Optional<CalibrationTemplate> findById(UUID idPlantilla) {
        List<Cabecera> cabeceras = jdbcTemplate.query(
                """
                SELECT n_nombre, n_familia, b_estado_activo, t_metodo_calibracion
                FROM plantilla_calibracion WHERE k_id_plantilla_calibracion = ?
                """,
                (fila, numero) -> new Cabecera(fila.getString("n_nombre"),
                        CalibrationFamily.valueOf(fila.getString("n_familia")), fila.getBoolean("b_estado_activo"),
                        fila.getString("t_metodo_calibracion")),
                idPlantilla);

        if (cabeceras.isEmpty()) {
            return Optional.empty();
        }

        Cabecera cabecera = cabeceras.getFirst();
        List<UUID> tipos = jdbcTemplate.query(
                "SELECT k_id_tipo_equipo FROM tipo_equipo_calibracion WHERE k_id_plantilla_calibracion = ?",
                (fila, numero) -> fila.getObject(1, UUID.class), idPlantilla);

        return Optional.of(CalibrationTemplate.rehydrate(idPlantilla, cabecera.nombre(), cabecera.familia(),
                cabecera.activa(), cabecera.metodo(), parametros(idPlantilla), tipos));
    }

    @Override
    @Transactional
    public Optional<CalibrationTemplate> findByIdForUpdate(UUID idPlantilla) {
        List<UUID> bloqueada = jdbcTemplate.query(
                "SELECT k_id_plantilla_calibracion FROM plantilla_calibracion WHERE k_id_plantilla_calibracion = ?"
                        + " FOR UPDATE",
                (fila, numero) -> fila.getObject(1, UUID.class), idPlantilla);

        return bloqueada.isEmpty() ? Optional.empty() : findById(idPlantilla);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> ownersOf(Collection<UUID> tipos) {
        if (tipos.isEmpty()) {
            return Map.of();
        }

        Map<UUID, UUID> duenas = new HashMap<>();
        new NamedParameterJdbcTemplate(jdbcTemplate).query(
                """
                SELECT k_id_tipo_equipo, k_id_plantilla_calibracion FROM tipo_equipo_calibracion
                WHERE k_id_tipo_equipo IN (:tipos)
                """,
                Map.of("tipos", List.copyOf(tipos)),
                fila -> {
                    duenas.put(fila.getObject(1, UUID.class), fila.getObject(2, UUID.class));
                });

        return duenas;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CalibrationTemplate> findByType(UUID idTipoEquipo) {
        List<UUID> ids = jdbcTemplate.query(
                """
                SELECT p.k_id_plantilla_calibracion
                FROM tipo_equipo_calibracion t
                JOIN plantilla_calibracion p ON p.k_id_plantilla_calibracion = t.k_id_plantilla_calibracion
                WHERE t.k_id_tipo_equipo = ? AND p.b_estado_activo
                """,
                (fila, numero) -> fila.getObject(1, UUID.class), idTipoEquipo);

        return ids.isEmpty() ? Optional.empty() : findById(ids.getFirst());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationTemplate> findAllActive() {
        return jdbcTemplate.query(
                        "SELECT k_id_plantilla_calibracion FROM plantilla_calibracion WHERE b_estado_activo",
                        (fila, numero) -> fila.getObject(1, UUID.class))
                .stream()
                .map(this::findById)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findActiveIdByName(String nombre) {
        return jdbcTemplate.query(
                """
                SELECT k_id_plantilla_calibracion FROM plantilla_calibracion
                WHERE b_estado_activo AND lower(btrim(n_nombre)) = lower(btrim(?))
                """,
                (fila, numero) -> fila.getObject(1, UUID.class), nombre).stream().findFirst();
    }

    /** Los parámetros vigentes de la calibración, con sus pruebas y sus puntos vigentes. */
    private List<CalibrationParameter> parametros(UUID idPlantilla) {

        Map<UUID, List<CalibrationPoint>> puntosDePrueba = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT pu.k_id_prueba_calibracion, pu.k_id_punto_calibracion, pu.i_orden, pu.d_valor,
                       pu.n_posicion, pu.d_emp, pu.b_emp_interpolado
                FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pa.b_estado_activo AND pr.b_estado_activo AND pu.b_estado_activo
                ORDER BY pu.i_orden
                """,
                fila -> {
                    puntosDePrueba
                            .computeIfAbsent(fila.getObject("k_id_prueba_calibracion", UUID.class),
                                    prueba -> new ArrayList<>())
                            .add(new CalibrationPoint(
                                    fila.getObject("k_id_punto_calibracion", UUID.class), fila.getInt("i_orden"),
                                    fila.getBigDecimal("d_valor"), fila.getString("n_posicion"),
                                    fila.getBigDecimal("d_emp"), fila.getBoolean("b_emp_interpolado")));
                },
                idPlantilla);

        Map<UUID, List<CalibrationTest>> pruebasDeParametro = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT pr.k_id_parametro_calibracion, pr.k_id_prueba_calibracion, pr.n_forma, pr.i_repeticiones,
                       pr.d_carga
                FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pa.b_estado_activo AND pr.b_estado_activo
                """,
                fila -> {
                    UUID prueba = fila.getObject("k_id_prueba_calibracion", UUID.class);
                    pruebasDeParametro
                            .computeIfAbsent(fila.getObject("k_id_parametro_calibracion", UUID.class),
                                    parametro -> new ArrayList<>())
                            .add(new CalibrationTest(
                                    prueba, CalibrationShape.valueOf(fila.getString("n_forma")),
                                    fila.getInt("i_repeticiones"), fila.getBigDecimal("d_carga"),
                                    puntosDePrueba.getOrDefault(prueba, List.of())));
                },
                idPlantilla);

        return jdbcTemplate.query(
                """
                SELECT k_id_parametro_calibracion, n_nombre, k_id_unidad_medida, i_orden, b_resolucion_en_cero
                FROM parametro_calibracion
                WHERE k_id_plantilla_calibracion = ? AND b_estado_activo
                ORDER BY i_orden
                """,
                (fila, numero) -> new CalibrationParameter(
                        fila.getObject("k_id_parametro_calibracion", UUID.class), fila.getString("n_nombre"),
                        fila.getObject("k_id_unidad_medida", UUID.class), fila.getInt("i_orden"),
                        fila.getBoolean("b_resolucion_en_cero"),
                        pruebasDeParametro.getOrDefault(
                                fila.getObject("k_id_parametro_calibracion", UUID.class), List.of())),
                idPlantilla);
    }

    @Override
    @Transactional
    public CalibrationTemplate save(CalibrationTemplate plantilla) {
        UUID idPlantilla = plantilla.getId();
        List<CalibrationParameter> parametros = plantilla.getParametros();

        // 0. La cabecera, antes que nada: sus parámetros la citan. Una nueva nace vigente; de una que ya está, solo
        // cambian el nombre y el método —ni la familia, que es fija, ni si está vigente, que es de saveAssociation—.
        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO plantilla_calibracion
                        (k_id_plantilla_calibracion, n_nombre, n_familia, b_estado_activo, t_metodo_calibracion)
                    VALUES (?, ?, ?, true, ?)
                    ON CONFLICT (k_id_plantilla_calibracion) DO UPDATE
                        SET n_nombre = EXCLUDED.n_nombre, t_metodo_calibracion = EXCLUDED.t_metodo_calibracion
                    """,
                    idPlantilla, plantilla.getNombre(), plantilla.getFamilia().name(), plantilla.getMetodo());
        } catch (DataIntegrityViolationException e) {
            // El servicio ya comprobó el nombre, pero dos altas a la vez pasan las dos esa comprobación: la segunda
            // choca aquí, y es el mismo 409 que si la hubiera visto.
            if (String.valueOf(NestedExceptionUtils.getMostSpecificCause(e).getMessage()).contains(INDICE_DEL_NOMBRE)) {
                throw new CalibrationTemplateNameTakenException(plantilla.getNombre());
            }
            throw e;
        }

        Set<UUID> parametrosQueQuedan = new HashSet<>();
        Set<UUID> pruebasQueQuedan = new HashSet<>();
        Set<UUID> puntosQueQuedan = new HashSet<>();
        for (CalibrationParameter parametro : parametros) {
            parametrosQueQuedan.add(parametro.id());
            for (CalibrationTest prueba : parametro.pruebas()) {
                pruebasQueQuedan.add(prueba.id());
                prueba.puntos().forEach(punto -> puntosQueQuedan.add(punto.id()));
            }
        }

        Set<UUID> parametrosVigentes = idsVigentes(
                "SELECT k_id_parametro_calibracion FROM parametro_calibracion"
                        + " WHERE k_id_plantilla_calibracion = ? AND b_estado_activo", idPlantilla);
        Set<UUID> pruebasVigentes = idsVigentes(
                """
                SELECT pr.k_id_prueba_calibracion
                FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pr.b_estado_activo
                """, idPlantilla);
        Set<UUID> puntosVigentes = idsVigentes(
                """
                SELECT pu.k_id_punto_calibracion
                FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_plantilla_calibracion = ? AND pu.b_estado_activo
                """, idPlantilla);

        // 1. Retirar lo que la plantilla ya no nombra: primero los hijos, que cuelgan de lo retirado.
        retirar("punto_calibracion", "k_id_punto_calibracion", puntosVigentes, puntosQueQuedan);
        retirar("prueba_calibracion", "k_id_prueba_calibracion", pruebasVigentes, pruebasQueQuedan);
        retirar("parametro_calibracion", "k_id_parametro_calibracion", parametrosVigentes, parametrosQueQuedan);

        // 2. Apartar lo que se conserva, para que el orden final no choque con el de hoy.
        for (UUID id : parametrosVigentes) {
            if (parametrosQueQuedan.contains(id)) {
                jdbcTemplate.update(
                        "UPDATE parametro_calibracion SET i_orden = i_orden + ?, n_nombre = k_id_parametro_calibracion::text"
                                + " WHERE k_id_parametro_calibracion = ?", DESPLAZAMIENTO, id);
            }
        }
        for (UUID id : puntosVigentes) {
            if (puntosQueQuedan.contains(id)) {
                jdbcTemplate.update(
                        "UPDATE punto_calibracion SET i_orden = i_orden + ? WHERE k_id_punto_calibracion = ?",
                        DESPLAZAMIENTO, id);
            }
        }

        // 3. Escribir cada nivel con su valor final.
        for (CalibrationParameter parametro : parametros) {
            jdbcTemplate.update(
                    """
                    INSERT INTO parametro_calibracion
                        (k_id_parametro_calibracion, k_id_plantilla_calibracion, n_nombre, k_id_unidad_medida, i_orden,
                         b_resolucion_en_cero, b_estado_activo)
                    VALUES (?, ?, ?, ?, ?, ?, true)
                    ON CONFLICT (k_id_parametro_calibracion) DO UPDATE
                        SET n_nombre = EXCLUDED.n_nombre, k_id_unidad_medida = EXCLUDED.k_id_unidad_medida,
                            i_orden = EXCLUDED.i_orden, b_resolucion_en_cero = EXCLUDED.b_resolucion_en_cero
                    """,
                    parametro.id(), idPlantilla, parametro.nombre(), parametro.idUnidad(), parametro.orden(),
                    parametro.resolucionEnCero());

            for (CalibrationTest prueba : parametro.pruebas()) {
                jdbcTemplate.update(
                        """
                        INSERT INTO prueba_calibracion
                            (k_id_prueba_calibracion, k_id_parametro_calibracion, n_forma, i_repeticiones, d_carga,
                             b_estado_activo)
                        VALUES (?, ?, ?, ?, ?, true)
                        ON CONFLICT (k_id_prueba_calibracion) DO UPDATE
                            SET i_repeticiones = EXCLUDED.i_repeticiones, d_carga = EXCLUDED.d_carga
                        """,
                        prueba.id(), parametro.id(), prueba.forma().name(), prueba.repeticiones(), prueba.carga());

                for (CalibrationPoint punto : prueba.puntos()) {
                    jdbcTemplate.update(
                            """
                            INSERT INTO punto_calibracion
                                (k_id_punto_calibracion, k_id_prueba_calibracion, i_orden, d_valor, n_posicion, d_emp,
                                 b_emp_interpolado, b_estado_activo)
                            VALUES (?, ?, ?, ?, ?, ?, ?, true)
                            ON CONFLICT (k_id_punto_calibracion) DO UPDATE
                                SET i_orden = EXCLUDED.i_orden, d_valor = EXCLUDED.d_valor,
                                    n_posicion = EXCLUDED.n_posicion, d_emp = EXCLUDED.d_emp,
                                    b_emp_interpolado = EXCLUDED.b_emp_interpolado
                            """,
                            punto.id(), prueba.id(), punto.orden(), punto.valor(), punto.posicion(), punto.emp(),
                            punto.empInterpolado());
                }
            }
        }

        return findById(idPlantilla).orElseThrow();
    }

    @Override
    @Transactional
    public CalibrationTemplate saveAssociation(CalibrationTemplate plantilla) {
        int filas = jdbcTemplate.update(
                "UPDATE plantilla_calibracion SET b_estado_activo = ? WHERE k_id_plantilla_calibracion = ?",
                plantilla.isEstadoActivo(), plantilla.getId());
        if (filas == 0) {
            throw new IllegalStateException("La calibración " + plantilla.getId() + " no está guardada");
        }

        guardarTipos(plantilla.getId(), plantilla.getTipos());

        return findById(plantilla.getId()).orElseThrow();
    }

    /**
     * Los tipos de la calibración: se borran los suyos que ya no nombra y se escribe cada uno con ella de dueña. Un
     * tipo que estaba en otra cambia de dueño en la misma fila; el servicio ya lo sacó de aquella.
     */
    private void guardarTipos(UUID plantilla, Set<UUID> tipos) {
        if (tipos.isEmpty()) {
            jdbcTemplate.update("DELETE FROM tipo_equipo_calibracion WHERE k_id_plantilla_calibracion = ?", plantilla);
        } else {
            new NamedParameterJdbcTemplate(jdbcTemplate).update(
                    """
                    DELETE FROM tipo_equipo_calibracion
                    WHERE k_id_plantilla_calibracion = :plantilla AND k_id_tipo_equipo NOT IN (:tipos)
                    """,
                    Map.of("plantilla", plantilla, "tipos", List.copyOf(tipos)));
        }

        for (UUID tipo : tipos) {
            jdbcTemplate.update(
                    """
                    INSERT INTO tipo_equipo_calibracion (k_id_tipo_equipo, k_id_plantilla_calibracion) VALUES (?, ?)
                    ON CONFLICT (k_id_tipo_equipo) DO UPDATE
                        SET k_id_plantilla_calibracion = EXCLUDED.k_id_plantilla_calibracion
                    """,
                    tipo, plantilla);
        }
    }

    private record Cabecera(String nombre, CalibrationFamily familia, boolean activa, String metodo) {
    }

    private Set<UUID> idsVigentes(String consulta, UUID tipo) {
        return new HashSet<>(jdbcTemplate.query(consulta, (fila, numero) -> fila.getObject(1, UUID.class), tipo));
    }

    private void retirar(String tabla, String llave, Set<UUID> vigentes, Set<UUID> quedan) {
        for (UUID id : vigentes) {
            if (!quedan.contains(id)) {
                jdbcTemplate.update("UPDATE " + tabla + " SET b_estado_activo = false WHERE " + llave + " = ?", id);
            }
        }
    }
}
