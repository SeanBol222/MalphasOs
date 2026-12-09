package com.malphasos.malphasos.client.infrastructure.output;

import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.ports.output.ClientOverviewPersistencePort;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * El listado de clientes en SQL, con sus sedes y ciudades contadas en la misma consulta (2026-12-04).
 *
 * <p>Por SQL y no por los agregados porque es una lectura para un listado paginado: armar cada cliente con
 * sus contactos y supervisores para quedarse con cuatro campos sería pedir de más. Las ciudades salen de la
 * tabla de {@code location}, a la que la sede ya apunta.
 */
@Component
@RequiredArgsConstructor
public class ClientOverviewPersistenceAdapter implements ClientOverviewPersistencePort {

    /** Sin tildes ni mayúsculas, en SQL. Su gemela en Java es {@link #sinTildes}. */
    private static final String NORMALIZAR = "translate(lower(%s), 'áéíóúüñ', 'aeiouun')";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public ClientOverview find(ClientOverviewQuery consulta, Set<UUID> visibles, Set<UUID> soloEstos) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String donde = donde(consulta, visibles, soloEstos, parametros);

        Long total = jdbc.queryForObject("SELECT count(*) FROM cliente c " + donde, parametros, Long.class);

        parametros.addValue("limite", consulta.tamano());
        parametros.addValue("desplazamiento", (long) consulta.pagina() * consulta.tamano());
        List<ClientOverview.Row> filas = jdbc.query(
                """
                SELECT c.k_id_cliente, c.n_sigla, c.n_razon_social, c.k_documento, c.n_tipo_identificacion,
                       c.b_estado_activo,
                       (SELECT count(*) FROM sede s
                        WHERE s.k_id_cliente = c.k_id_cliente AND s.b_estado_activo) AS sedes,
                       (SELECT array_agg(DISTINCT ci.n_nombre_ciudad ORDER BY ci.n_nombre_ciudad)
                        FROM sede s JOIN ciudad ci ON ci.k_id_ciudad = s.k_id_ciudad
                        WHERE s.k_id_cliente = c.k_id_cliente AND s.b_estado_activo) AS ciudades
                FROM cliente c
                """ + donde + """
                ORDER BY %s, c.k_id_cliente
                LIMIT :limite OFFSET :desplazamiento
                """.formatted(NORMALIZAR.formatted("c.n_razon_social")),
                parametros,
                (fila, numero) -> fila(fila));

        return new ClientOverview(filas, total == null ? 0 : total, consulta.pagina(), consulta.tamano(),
                new ClientOverview.Totals(0, 0, null));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> ids(ClientOverviewQuery consulta, Set<UUID> visibles) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();

        return jdbc.query("SELECT c.k_id_cliente FROM cliente c " + donde(consulta, visibles, null, parametros),
                parametros,
                (fila, numero) -> fila.getObject("k_id_cliente", UUID.class));
    }

    @Override
    @Transactional(readOnly = true)
    public ClientOverview.Totals totals(Set<UUID> visibles) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String filtro = visibles == null ? "" : "AND c.k_id_cliente IN (:visibles)";
        parametros.addValue("visibles", visibles);

        return jdbc.queryForObject(
                """
                SELECT count(*) AS clientes,
                       coalesce(sum((SELECT count(*) FROM sede s
                                     WHERE s.k_id_cliente = c.k_id_cliente AND s.b_estado_activo)), 0) AS sedes
                FROM cliente c
                WHERE c.b_estado_activo
                """ + filtro,
                parametros,
                (fila, numero) -> new ClientOverview.Totals(fila.getLong("clientes"), fila.getLong("sedes"), null));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> areasOf(Collection<UUID> idsClientes) {
        if (idsClientes == null || idsClientes.isEmpty()) {
            return Map.of();
        }

        return areas("s.k_id_cliente IN (:clientes)", new MapSqlParameterSource("clientes", idsClientes));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> areasOfActiveClients(Set<UUID> visibles) {
        MapSqlParameterSource parametros = new MapSqlParameterSource("visibles", visibles);
        String filtro = visibles == null ? "" : " AND c.k_id_cliente IN (:visibles)";

        return areas("c.b_estado_activo" + filtro, parametros);
    }

    private Map<UUID, UUID> areas(String condicion, MapSqlParameterSource parametros) {
        Map<UUID, UUID> clienteDeCadaArea = new HashMap<>();

        jdbc.query(
                """
                SELECT a.k_id_area_servicio, s.k_id_cliente
                FROM area_servicio a
                JOIN sede s ON s.k_id_sede = a.k_id_sede
                JOIN cliente c ON c.k_id_cliente = s.k_id_cliente
                WHERE\s""" + condicion,
                parametros,
                fila -> {
                    clienteDeCadaArea.put(
                            fila.getObject("k_id_area_servicio", UUID.class),
                            fila.getObject("k_id_cliente", UUID.class));
                });

        return clienteDeCadaArea;
    }

    private static String donde(
            ClientOverviewQuery consulta, Set<UUID> visibles, Set<UUID> soloEstos, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        condiciones.add("c.b_estado_activo = :activos");
        parametros.addValue("activos", !consulta.retirados());

        if (visibles != null) {
            condiciones.add("c.k_id_cliente IN (:visibles)");
            parametros.addValue("visibles", visibles);
        }

        if (soloEstos != null) {
            condiciones.add("c.k_id_cliente IN (:soloEstos)");
            parametros.addValue("soloEstos", soloEstos);
        }

        // Una sede abierta en esa ciudad: la de una cerrada ya no es donde se le presta el servicio.
        if (consulta.idCiudad() != null) {
            condiciones.add("""
                    EXISTS (SELECT 1 FROM sede s
                            WHERE s.k_id_cliente = c.k_id_cliente AND s.b_estado_activo
                              AND s.k_id_ciudad = :ciudad)""");
            parametros.addValue("ciudad", consulta.idCiudad());
        }

        if (consulta.idSupervisor() != null) {
            condiciones.add("""
                    EXISTS (SELECT 1 FROM supervisor_cliente sc
                            WHERE sc.k_id_cliente = c.k_id_cliente AND sc.b_estado_activo
                              AND sc.k_identificador = :supervisor)""");
            parametros.addValue("supervisor", consulta.idSupervisor());
        }

        if (consulta.texto() != null) {
            condiciones.add(List.of("c.n_razon_social", "c.n_sigla", "c.k_documento").stream()
                    .map(columna -> NORMALIZAR.formatted(columna) + " LIKE :texto ESCAPE '\\'")
                    .reduce((a, b) -> a + " OR " + b)
                    .map(o -> "(" + o + ")")
                    .orElseThrow());
            parametros.addValue("texto", "%" + escaparLike(sinTildes(consulta.texto())) + "%");
        }

        return "WHERE " + String.join(" AND ", condiciones) + "\n";
    }

    private static ClientOverview.Row fila(ResultSet fila) throws SQLException {
        Array ciudades = fila.getArray("ciudades");

        return new ClientOverview.Row(
                fila.getObject("k_id_cliente", UUID.class),
                fila.getString("n_sigla"),
                fila.getString("n_razon_social"),
                fila.getString("k_documento"),
                IdentificationType.desdeEsquema(fila.getString("n_tipo_identificacion")),
                fila.getBoolean("b_estado_activo"),
                ciudades == null ? List.of() : Arrays.asList((String[]) ciudades.getArray()),
                fila.getLong("sedes"),
                null,
                null,
                null);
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
