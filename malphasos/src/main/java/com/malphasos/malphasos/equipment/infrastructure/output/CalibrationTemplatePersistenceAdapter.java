package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda la plantilla de calibración de cada tipo con SQL y no con JPA, por la misma razón que los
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
 * Retirar la plantilla retira sus parámetros y deja la cabecera, que no puede borrarse mientras haya filas
 * retiradas que la citan; sin parámetros vigentes, la plantilla se lee como vacía y sin método.
 */
@Component
@RequiredArgsConstructor
public class CalibrationTemplatePersistenceAdapter implements CalibrationTemplatePersistencePort {

    /** Lo que se suma al orden de lo que se conserva mientras se reescribe: por encima de cualquier orden real. */
    private static final int DESPLAZAMIENTO = 1_000_000;

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public CalibrationTemplate findByType(UUID idTipoEquipo) {
        List<String> metodos = jdbcTemplate.queryForList(
                "SELECT t_metodo_calibracion FROM plantilla_calibracion WHERE k_id_tipo_equipo = ?",
                String.class, idTipoEquipo);

        Map<UUID, List<CalibrationPoint>> puntosDePrueba = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT pu.k_id_prueba_calibracion, pu.k_id_punto_calibracion, pu.i_orden, pu.d_valor,
                       pu.n_posicion, pu.d_emp, pu.b_emp_interpolado
                FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pa.b_estado_activo AND pr.b_estado_activo AND pu.b_estado_activo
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
                idTipoEquipo);

        Map<UUID, List<CalibrationTest>> pruebasDeParametro = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT pr.k_id_parametro_calibracion, pr.k_id_prueba_calibracion, pr.n_forma, pr.i_repeticiones,
                       pr.d_carga
                FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pa.b_estado_activo AND pr.b_estado_activo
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
                idTipoEquipo);

        List<CalibrationParameter> parametros = jdbcTemplate.query(
                """
                SELECT k_id_parametro_calibracion, n_nombre, k_id_unidad_medida, i_orden, b_resolucion_en_cero
                FROM parametro_calibracion
                WHERE k_id_tipo_equipo = ? AND b_estado_activo
                ORDER BY i_orden
                """,
                (fila, numero) -> new CalibrationParameter(
                        fila.getObject("k_id_parametro_calibracion", UUID.class), fila.getString("n_nombre"),
                        fila.getObject("k_id_unidad_medida", UUID.class), fila.getInt("i_orden"),
                        fila.getBoolean("b_resolucion_en_cero"),
                        pruebasDeParametro.getOrDefault(
                                fila.getObject("k_id_parametro_calibracion", UUID.class), List.of())),
                idTipoEquipo);

        return CalibrationTemplate.rehydrate(idTipoEquipo, metodos.isEmpty() ? null : metodos.getFirst(), parametros);
    }

    @Override
    @Transactional
    public CalibrationTemplate save(CalibrationTemplate plantilla) {
        UUID tipo = plantilla.getIdTipoEquipo();
        List<CalibrationParameter> parametros = plantilla.getParametros();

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
                        + " WHERE k_id_tipo_equipo = ? AND b_estado_activo", tipo);
        Map<UUID, UUID> unidadesDeAntes = new HashMap<>();
        jdbcTemplate.query(
                "SELECT k_id_parametro_calibracion, k_id_unidad_medida FROM parametro_calibracion"
                        + " WHERE k_id_tipo_equipo = ? AND b_estado_activo",
                fila -> {
                    unidadesDeAntes.put(
                            fila.getObject("k_id_parametro_calibracion", UUID.class),
                            fila.getObject("k_id_unidad_medida", UUID.class));
                },
                tipo);
        Set<UUID> pruebasVigentes = idsVigentes(
                """
                SELECT pr.k_id_prueba_calibracion
                FROM prueba_calibracion pr
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pr.b_estado_activo
                """, tipo);
        Set<UUID> puntosVigentes = idsVigentes(
                """
                SELECT pu.k_id_punto_calibracion
                FROM punto_calibracion pu
                JOIN prueba_calibracion pr ON pr.k_id_prueba_calibracion = pu.k_id_prueba_calibracion
                JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                WHERE pa.k_id_tipo_equipo = ? AND pu.b_estado_activo
                """, tipo);

        // 1. Retirar lo que la plantilla ya no nombra: primero los hijos, que cuelgan de lo retirado.
        retirar("punto_calibracion", "k_id_punto_calibracion", puntosVigentes, puntosQueQuedan);
        retirar("prueba_calibracion", "k_id_prueba_calibracion", pruebasVigentes, pruebasQueQuedan);
        retirar("parametro_calibracion", "k_id_parametro_calibracion", parametrosVigentes, parametrosQueQuedan);

        if (parametros.isEmpty()) {
            return findByType(tipo);
        }

        jdbcTemplate.update(
                """
                INSERT INTO plantilla_calibracion (k_id_tipo_equipo, t_metodo_calibracion) VALUES (?, ?)
                ON CONFLICT (k_id_tipo_equipo) DO UPDATE SET t_metodo_calibracion = EXCLUDED.t_metodo_calibracion
                """,
                tipo, plantilla.getMetodo());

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

        // Un parámetro que conserva su identificador con otra unidad pierde los patrones admitidos: se admitieron
        // para la unidad de antes. Se compara con lo que hay en la base y no con lo que dice el agregado, para que
        // esto no dependa de quien lo llame.
        for (CalibrationParameter parametro : parametros) {
            UUID unidadDeAntes = unidadesDeAntes.get(parametro.id());

            if (unidadDeAntes != null && !unidadDeAntes.equals(parametro.idUnidad())) {
                jdbcTemplate.update(
                        "DELETE FROM patron_parametro_calibracion WHERE k_id_parametro_calibracion = ?",
                        parametro.id());
            }
        }

        // 3. Escribir cada nivel con su valor final.
        for (CalibrationParameter parametro : parametros) {
            jdbcTemplate.update(
                    """
                    INSERT INTO parametro_calibracion
                        (k_id_parametro_calibracion, k_id_tipo_equipo, n_nombre, k_id_unidad_medida, i_orden,
                         b_resolucion_en_cero, b_estado_activo)
                    VALUES (?, ?, ?, ?, ?, ?, true)
                    ON CONFLICT (k_id_parametro_calibracion) DO UPDATE
                        SET n_nombre = EXCLUDED.n_nombre, k_id_unidad_medida = EXCLUDED.k_id_unidad_medida,
                            i_orden = EXCLUDED.i_orden, b_resolucion_en_cero = EXCLUDED.b_resolucion_en_cero
                    """,
                    parametro.id(), tipo, parametro.nombre(), parametro.idUnidad(), parametro.orden(),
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

        return findByType(tipo);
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
