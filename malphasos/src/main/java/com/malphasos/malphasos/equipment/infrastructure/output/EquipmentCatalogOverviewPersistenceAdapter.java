package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentCatalogOverviewPersistencePort;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las consultas del catálogo para sus listados, en SQL (2026-12-04).
 *
 * <p>Por SQL y no por los agregados porque son lecturas para un listado: contar los modelos de un tipo
 * armando los 1442 modelos, o los pasos de su protocolo con el texto entero de cada uno, sería pedir de
 * más. Los tipos de la página sí se leen enteros, pero los lee el servicio por su puerto.
 */
@Component
@RequiredArgsConstructor
public class EquipmentCatalogOverviewPersistenceAdapter implements EquipmentCatalogOverviewPersistencePort {

    /** Sin tildes ni mayúsculas, en SQL. Su gemela en Java es {@link #sinTildes}. */
    private static final String NORMALIZAR = "translate(lower(%s), 'áéíóúüñ', 'aeiouun')";

    /**
     * Donde se busca: el nombre, la tecnología y el nombre de las magnitudes que se le verifican hoy —
     * «temperatura» encuentra el termohigrómetro y la nevera aunque ninguno lo lleve en el nombre—.
     */
    private static final String TEXTO = NORMALIZAR.formatted("""
            concat_ws(' ', t.n_nombre_tipo_equipo, t.t_tecnologia_predominante,
                      (SELECT string_agg(m.n_nombre_magnitud, ' ')
                       FROM verificacion_tipo_equipo v
                       JOIN unidad_medida u ON u.k_id_unidad_medida = v.k_id_unidad_medida
                       JOIN magnitud m ON m.k_id_magnitud = u.k_id_magnitud
                       WHERE v.k_id_tipo_equipo = t.k_id_tipo_equipo AND v.b_estado_activo))""");

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public EquipmentTypeOverview.Page findTypePage(EquipmentTypeOverviewQuery consulta) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String donde = donde(consulta, parametros);

        Long total = jdbc.queryForObject("SELECT count(*) FROM tipo_equipo t " + donde, parametros, Long.class);

        parametros.addValue("limite", consulta.tamano());
        parametros.addValue("desplazamiento", (long) consulta.pagina() * consulta.tamano());
        String sentido = consulta.descendente() ? "DESC" : "ASC";
        List<UUID> ids = jdbc.queryForList(
                "SELECT t.k_id_tipo_equipo FROM tipo_equipo t " + donde
                        + "ORDER BY " + NORMALIZAR.formatted("t.n_nombre_tipo_equipo") + " " + sentido
                        + ", t.k_id_tipo_equipo " + sentido + "\n"
                        + "LIMIT :limite OFFSET :desplazamiento",
                parametros,
                UUID.class);

        return new EquipmentTypeOverview.Page(ids, total == null ? 0 : total);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, EquipmentTypeOverview.Stats> typeStats(Collection<UUID> idsTipos) {
        Map<UUID, EquipmentTypeOverview.Stats> porTipo = new HashMap<>();
        if (idsTipos == null || idsTipos.isEmpty()) {
            return porTipo;
        }

        jdbc.query(
                """
                SELECT t.k_id_tipo_equipo,
                       (SELECT count(*) FROM modelo mo
                        JOIN equipo e ON e.k_id_equipo = mo.k_id_equipo
                        WHERE e.k_id_tipo_equipo = t.k_id_tipo_equipo AND mo.b_estado_activo) AS modelos,
                       (SELECT count(*) FROM protocolo_tipo_equipo a
                        WHERE a.k_id_tipo_equipo = t.k_id_tipo_equipo AND a.b_estado_activo) AS pasos,
                       (SELECT p.n_nombre FROM protocolo_tipo_equipo a
                        JOIN protocolo p ON p.k_id_protocolo = a.k_id_protocolo
                        WHERE a.k_id_tipo_equipo = t.k_id_tipo_equipo AND a.b_estado_activo
                        ORDER BY a.i_prioridad
                        LIMIT 1) AS primero
                FROM tipo_equipo t
                WHERE t.k_id_tipo_equipo IN (:tipos)
                """,
                new MapSqlParameterSource("tipos", idsTipos),
                fila -> {
                    porTipo.put(fila.getObject("k_id_tipo_equipo", UUID.class), new EquipmentTypeOverview.Stats(
                            fila.getLong("modelos"), fila.getInt("pasos"), fila.getString("primero")));
                });

        return porTipo;
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogEquipmentOverview findEquipmentPage(CatalogEquipmentOverviewQuery consulta) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String desde = """
                FROM equipo e
                JOIN tipo_equipo t ON t.k_id_tipo_equipo = e.k_id_tipo_equipo
                JOIN marca m ON m.k_id_marca = e.k_id_marca
                """;
        List<String> condiciones = palabras(consulta.texto(),
                NORMALIZAR.formatted("concat_ws(' ', t.n_nombre_tipo_equipo, m.n_nombre_marca)"), parametros);
        igual(condiciones, "e.k_id_tipo_equipo", "tipo", consulta.idTipo(), parametros);
        igual(condiciones, "e.k_id_marca", "marca", consulta.idMarca(), parametros);
        retirados(condiciones, "e", consulta.retirados());
        String donde = donde(condiciones);

        Long total = jdbc.queryForObject("SELECT count(*) " + desde + donde, parametros, Long.class);

        parametros.addValue("limite", consulta.tamano());
        parametros.addValue("desplazamiento", (long) consulta.pagina() * consulta.tamano());
        String sentido = consulta.descendente() ? "DESC" : "ASC";
        List<CatalogEquipmentOverview.Row> filas = jdbc.query(
                "SELECT e.k_id_equipo, t.k_id_tipo_equipo, t.n_nombre_tipo_equipo, m.k_id_marca, m.n_nombre_marca, "
                        + "e.b_estado_activo " + desde + donde
                        + "ORDER BY " + NORMALIZAR.formatted("t.n_nombre_tipo_equipo") + " " + sentido + ", "
                        + NORMALIZAR.formatted("m.n_nombre_marca") + " " + sentido
                        + ", e.k_id_equipo " + sentido + "\n"
                        + "LIMIT :limite OFFSET :desplazamiento",
                parametros,
                (fila, numero) -> new CatalogEquipmentOverview.Row(
                        fila.getObject("k_id_equipo", UUID.class),
                        fila.getObject("k_id_tipo_equipo", UUID.class),
                        fila.getString("n_nombre_tipo_equipo"),
                        fila.getObject("k_id_marca", UUID.class),
                        fila.getString("n_nombre_marca"),
                        fila.getBoolean("b_estado_activo")));

        return new CatalogEquipmentOverview(filas, total == null ? 0 : total, consulta.pagina(), consulta.tamano());
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogModelOverview findModelPage(CatalogModelOverviewQuery consulta) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String desde = """
                FROM modelo mo
                JOIN equipo e ON e.k_id_equipo = mo.k_id_equipo
                JOIN tipo_equipo t ON t.k_id_tipo_equipo = e.k_id_tipo_equipo
                JOIN marca m ON m.k_id_marca = e.k_id_marca
                JOIN fabricante f ON f.k_id_fabricante = mo.k_id_fabricante
                """;
        List<String> condiciones = palabras(consulta.texto(), NORMALIZAR.formatted(
                "concat_ws(' ', mo.n_nombre_modelo, t.n_nombre_tipo_equipo, m.n_nombre_marca, "
                        + "f.n_nombre_fabricante, mo.n_invima)"),
                parametros);
        igual(condiciones, "e.k_id_tipo_equipo", "tipo", consulta.idTipo(), parametros);
        igual(condiciones, "e.k_id_marca", "marca", consulta.idMarca(), parametros);
        igual(condiciones, "mo.k_id_fabricante", "fabricante", consulta.idFabricante(), parametros);
        si(condiciones, consulta.conInvima(), "(mo.n_invima IS NOT NULL AND btrim(mo.n_invima) <> '')");
        retirados(condiciones, "mo", consulta.retirados());
        String donde = donde(condiciones);

        Long total = jdbc.queryForObject("SELECT count(*) " + desde + donde, parametros, Long.class);

        parametros.addValue("limite", consulta.tamano());
        parametros.addValue("desplazamiento", (long) consulta.pagina() * consulta.tamano());
        String sentido = consulta.descendente() ? "DESC" : "ASC";
        List<CatalogModelOverview.Row> filas = jdbc.query(
                "SELECT mo.k_id_modelo, mo.n_nombre_modelo, e.k_id_equipo, t.n_nombre_tipo_equipo, m.n_nombre_marca, "
                        + "f.k_id_fabricante, f.n_nombre_fabricante, mo.n_invima, mo.b_estado_activo "
                        + desde + donde
                        + "ORDER BY " + NORMALIZAR.formatted("mo.n_nombre_modelo") + " " + sentido
                        + ", mo.k_id_modelo " + sentido + "\n"
                        + "LIMIT :limite OFFSET :desplazamiento",
                parametros,
                (fila, numero) -> new CatalogModelOverview.Row(
                        fila.getObject("k_id_modelo", UUID.class),
                        fila.getString("n_nombre_modelo"),
                        fila.getObject("k_id_equipo", UUID.class),
                        fila.getString("n_nombre_tipo_equipo"),
                        fila.getString("n_nombre_marca"),
                        fila.getObject("k_id_fabricante", UUID.class),
                        fila.getString("n_nombre_fabricante"),
                        fila.getString("n_invima"),
                        fila.getBoolean("b_estado_activo")));

        return new CatalogModelOverview(filas, total == null ? 0 : total, consulta.pagina(), consulta.tamano());
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogCounts counts() {
        return jdbc.queryForObject(
                """
                SELECT (SELECT count(*) FROM tipo_equipo WHERE b_estado_activo) AS tipos,
                       (SELECT count(*) FROM marca WHERE b_estado_activo) AS marcas,
                       (SELECT count(*) FROM fabricante WHERE b_estado_activo) AS fabricantes,
                       (SELECT count(*) FROM equipo WHERE b_estado_activo) AS equipos,
                       (SELECT count(*) FROM modelo WHERE b_estado_activo) AS modelos,
                       (SELECT count(*) FROM protocolo WHERE b_estado_activo) AS protocolos,
                       (SELECT count(*) FROM equipo_patron WHERE b_estado_activo) AS patrones
                """,
                new MapSqlParameterSource(),
                (fila, numero) -> new CatalogCounts(
                        fila.getLong("tipos"), fila.getLong("marcas"), fila.getLong("fabricantes"),
                        fila.getLong("equipos"), fila.getLong("modelos"), fila.getLong("protocolos"),
                        fila.getLong("patrones")));
    }

    private static String donde(EquipmentTypeOverviewQuery consulta, MapSqlParameterSource parametros) {
        List<String> condiciones = palabras(consulta.texto(), TEXTO, parametros);
        if (consulta.tecnologia() != null) {
            condiciones.add("t.t_tecnologia_predominante = :tecnologia");
            parametros.addValue("tecnologia", consulta.tecnologia());
        }
        si(condiciones, consulta.conVerificacion(), """
                EXISTS (SELECT 1 FROM verificacion_tipo_equipo v
                        WHERE v.k_id_tipo_equipo = t.k_id_tipo_equipo AND v.b_estado_activo)""");
        si(condiciones, consulta.conProtocolo(), """
                EXISTS (SELECT 1 FROM protocolo_tipo_equipo a
                        WHERE a.k_id_tipo_equipo = t.k_id_tipo_equipo AND a.b_estado_activo)""");
        retirados(condiciones, "t", consulta.retirados());

        return donde(condiciones);
    }

    /** Las condiciones unidas con AND, o nada si no hay ninguna. */
    private static String donde(List<String> condiciones) {
        return condiciones.isEmpty() ? "" : "WHERE " + String.join(" AND ", condiciones) + "\n";
    }

    /** La columna igual al valor, si hay valor (2026-12-06). */
    private static void igual(
            List<String> condiciones, String columna, String nombre, Object valor, MapSqlParameterSource parametros) {
        if (valor != null) {
            condiciones.add(columna + " = :" + nombre);
            parametros.addValue(nombre, valor);
        }
    }

    /** Que se cumpla —true— o que no —false— la condición dada; nulo no filtra (2026-12-06). */
    private static void si(List<String> condiciones, Boolean cumple, String condicion) {
        if (cumple != null) {
            condiciones.add(cumple ? condicion : "NOT " + condicion);
        }
    }

    /** Solo los retirados —true— o solo los activos —false— de la tabla con ese alias; nulo, los dos. */
    private static void retirados(List<String> condiciones, String alias, Boolean retirados) {
        if (retirados != null) {
            condiciones.add((retirados ? "NOT " : "") + alias + ".b_estado_activo");
        }
    }

    /** Cada palabra de lo buscado, sin tildes ni mayúsculas, tiene que estar en el texto dado. */
    private static List<String> palabras(String buscado, String texto, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        if (buscado == null) {
            return condiciones;
        }

        List<String> palabras = Arrays.stream(sinTildes(buscado).split(" "))
                .filter(palabra -> !palabra.isBlank())
                .toList();
        for (int i = 0; i < palabras.size(); i++) {
            condiciones.add(texto + " LIKE :palabra" + i + " ESCAPE '\\'");
            parametros.addValue("palabra" + i, "%" + escaparLike(palabras.get(i)) + "%");
        }

        return condiciones;
    }

    /** Sin tildes, en minúsculas y con los espacios de más colapsados, como el buscador de la pantalla. */
    static String sinTildes(String texto) {
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("\\s+", " ");
    }

    /** Lo que escribe quien busca es texto, no un patrón: «50%» busca un cincuenta por ciento. */
    static String escaparLike(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
