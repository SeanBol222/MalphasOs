package com.malphasos.malphasos.person.infrastructure.output;

import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.application.ports.output.PersonOverviewPersistencePort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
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
 * El listado de personas en SQL, con el correo de cada una en la misma consulta (2026-12-04).
 *
 * <p>Por SQL y no por el agregado porque es una lectura para un listado paginado: armar cada persona con
 * todos sus correos y teléfonos para quedarse con uno sería pedir de más.
 */
@Component
@RequiredArgsConstructor
public class PersonOverviewPersistenceAdapter implements PersonOverviewPersistencePort {

    /** Sin tildes ni mayúsculas, en SQL. Su gemela en Java es {@link #sinTildes}. */
    private static final String NORMALIZAR = "translate(lower(%s), 'áéíóúüñ', 'aeiouun')";

    /** El nombre completo como lo pinta la pantalla: las partes que tiene, separadas por un espacio. */
    private static final String NOMBRE = NORMALIZAR.formatted(
            "concat_ws(' ', p.n_primer_nombre, p.n_segundo_nombre, p.n_primer_apellido, p.n_segundo_apellido)");

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public PersonOverview find(PersonOverviewQuery consulta) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String donde = donde(consulta, parametros);

        Long total = jdbc.queryForObject("SELECT count(*) FROM persona p " + donde, parametros, Long.class);

        parametros.addValue("limite", consulta.tamano());
        parametros.addValue("desplazamiento", (long) consulta.pagina() * consulta.tamano());
        List<PersonOverview.Row> filas = jdbc.query(
                """
                SELECT p.k_identificador, p.k_cedula, p.n_primer_nombre, p.n_segundo_nombre, p.n_primer_apellido,
                       p.n_segundo_apellido, p.t_tipo_persona, p.b_estado_activo,
                       (SELECT c.n_correo_persona FROM correo_persona c
                        WHERE c.k_identificador = p.k_identificador AND c.b_estado_activo
                        ORDER BY c.b_principal DESC, c.n_correo_persona
                        LIMIT 1) AS correo
                FROM persona p
                """ + donde + """
                ORDER BY %s, p.k_identificador
                LIMIT :limite OFFSET :desplazamiento
                """.formatted(NOMBRE),
                parametros,
                (fila, numero) -> fila(fila));

        return new PersonOverview(filas, total == null ? 0 : total, consulta.pagina(), consulta.tamano(), Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<PersonType, Long> countByType() {
        Map<PersonType, Long> porTipo = new EnumMap<>(PersonType.class);

        jdbc.query(
                "SELECT t_tipo_persona, count(*) AS cuantas FROM persona GROUP BY t_tipo_persona",
                new MapSqlParameterSource(),
                fila -> {
                    porTipo.put(PersonType.valueOf(fila.getString("t_tipo_persona")), fila.getLong("cuantas"));
                });

        return porTipo;
    }

    private static String donde(PersonOverviewQuery consulta, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();

        if (!consulta.tipos().isEmpty()) {
            condiciones.add("p.t_tipo_persona IN (:tipos)");
            parametros.addValue("tipos", consulta.tipos().stream().map(PersonType::name).toList());
        }

        if (consulta.texto() != null) {
            condiciones.add("(" + NOMBRE + " LIKE :texto ESCAPE '\\' OR p.k_cedula LIKE :texto ESCAPE '\\')");
            parametros.addValue("texto", "%" + escaparLike(sinTildes(consulta.texto())) + "%");
        }

        return condiciones.isEmpty() ? "" : "WHERE " + String.join(" AND ", condiciones) + "\n";
    }

    private static PersonOverview.Row fila(ResultSet fila) throws SQLException {
        return new PersonOverview.Row(
                fila.getObject("k_identificador", UUID.class),
                fila.getString("k_cedula"),
                fila.getString("n_primer_nombre"),
                fila.getString("n_segundo_nombre"),
                fila.getString("n_primer_apellido"),
                fila.getString("n_segundo_apellido"),
                PersonType.valueOf(fila.getString("t_tipo_persona")),
                fila.getBoolean("b_estado_activo"),
                fila.getString("correo"),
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
