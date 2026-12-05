package com.malphasos.malphasos.person;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.application.model.overview.SupervisedClient;
import com.malphasos.malphasos.person.application.ports.input.PersonOverviewServicePort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * El listado de personas (2026-12-04), contra PostgreSQL real: la página, la búsqueda, el tipo, el correo y
 * los clientes que supervisa cada una, que da {@code client} por su adaptador real.
 *
 * <p>La base de pruebas la comparten otras clases y puede traer personas suyas: cada prueba busca por un
 * apellido propio, y los conteos por tipo se comparan contra los de antes.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PersonOverviewIntegrationTest {

    @Autowired private PersonOverviewServicePort servicio;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<UUID> personas = new ArrayList<>();
    private final List<UUID> clientes = new ArrayList<>();
    private final String apellido = "Prueba" + Long.toString(Math.floorMod(System.nanoTime(), 1_000_000_000L), 36);

    @AfterEach
    void limpiar() {
        for (UUID persona : personas) {
            jdbcTemplate.update("DELETE FROM supervisor_cliente WHERE k_identificador = ?", persona);
            jdbcTemplate.update("DELETE FROM correo_persona WHERE k_identificador = ?", persona);
            jdbcTemplate.update("DELETE FROM persona WHERE k_identificador = ?", persona);
        }
        for (UUID cliente : clientes) {
            jdbcTemplate.update("DELETE FROM cliente WHERE k_id_cliente = ?", cliente);
        }
    }

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private UUID unaPersona(String nombre, String segundoApellido, PersonType tipo, boolean activa) {
        UUID persona = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, n_segundo_apellido,
                                     t_tipo_persona, b_estado_activo)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                persona, unico(), nombre, apellido, segundoApellido, tipo.name(), activa);
        personas.add(persona);
        return persona;
    }

    private void unCorreo(UUID persona, String correo, boolean activo, boolean principal) {
        jdbcTemplate.update(
                """
                INSERT INTO correo_persona (k_id_correo_persona, n_correo_persona, k_identificador, b_estado_activo, b_principal)
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), correo, persona, activo, principal);
    }

    private UUID unCliente(String razonSocial) {
        return unCliente(razonSocial, UUID.randomUUID());
    }

    /** Con el identificador dado: para que el orden por razón social no salga igual por azar. */
    private UUID unCliente(String razonSocial, UUID cliente) {
        jdbcTemplate.update(
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social) VALUES (?, ?, 'NIT_juridico', ?)",
                cliente, unico(), razonSocial);
        clientes.add(cliente);
        return cliente;
    }

    private void supervisa(UUID persona, UUID cliente, String cargo, boolean vigente) {
        jdbcTemplate.update(
                "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente, n_cargo, b_estado_activo) VALUES (?, ?, ?, ?)",
                persona, cliente, cargo, vigente);
    }

    private PersonOverview buscar(Set<PersonType> tipos, int pagina, int tamano) {
        return servicio.list(new PersonOverviewQuery(apellido, tipos, true, pagina, tamano));
    }

    @Test
    @DisplayName("por nombre completo sin distinguir mayusculas ni tildes, y por paginas con el total de la busqueda")
    void ordenYPaginas() {
        unaPersona("zoe", null, PersonType.ENGINEER, true);
        unaPersona("Álvaro", null, PersonType.SUPERVISOR, true);
        unaPersona("Camila", null, PersonType.ADMIN, false);
        unaPersona("beatriz", null, PersonType.SUPERVISOR, true);

        PersonOverview primera = buscar(Set.of(), 0, 3);
        PersonOverview segunda = buscar(Set.of(), 1, 3);

        assertThat(primera.filas()).extracting(PersonOverview.Row::primerNombre)
                .containsExactly("Álvaro", "beatriz", "Camila");
        assertThat(segunda.filas()).extracting(PersonOverview.Row::primerNombre).containsExactly("zoe");
        assertThat(primera.total()).isEqualTo(4);
        assertThat(segunda.total()).isEqualTo(4);
        // Las retiradas también se listan, y dicen que lo están.
        assertThat(primera.filas().get(2).estadoActivo()).isFalse();
    }

    @Test
    @DisplayName("busca en el nombre completo sin tildes, con el segundo apellido, y en la cedula")
    void busqueda() {
        UUID nunez = unaPersona("Ana", "Núñez", PersonType.SUPERVISOR, true);
        unaPersona("Pedro", "Gómez", PersonType.ENGINEER, true);
        String cedula = jdbcTemplate.queryForObject(
                "SELECT k_cedula FROM persona WHERE k_identificador = ?", String.class, nunez);

        assertThat(servicio.list(new PersonOverviewQuery("ANA " + apellido + " nunez", Set.of(), false, 0, 15))
                .filas()).extracting(PersonOverview.Row::id).containsExactly(nunez);
        assertThat(servicio.list(new PersonOverviewQuery(cedula, Set.of(), false, 0, 15)).filas())
                .extracting(PersonOverview.Row::id).containsExactly(nunez);
        // Lo que se escribe es texto, no un patrón.
        assertThat(servicio.list(new PersonOverviewQuery(apellido + "%", Set.of(), false, 0, 15)).total())
                .isZero();
    }

    @Test
    @DisplayName("el filtro por tipo deja solo esos tipos, y el administrador junta a los dos de la casa")
    void porTipo() {
        unaPersona("Ingrid", null, PersonType.ENGINEER, true);
        unaPersona("Adela", null, PersonType.ADMIN, true);
        unaPersona("Simon", null, PersonType.SUPER_ADMIN, true);
        unaPersona("Sara", null, PersonType.SUPERVISOR, true);

        assertThat(buscar(Set.of(PersonType.ADMIN, PersonType.SUPER_ADMIN), 0, 15).filas())
                .extracting(PersonOverview.Row::primerNombre).containsExactly("Adela", "Simon");
        assertThat(buscar(Set.of(PersonType.ENGINEER), 0, 15).total()).isEqualTo(1);
    }

    @Test
    @DisplayName("los conteos por tipo son de todas las personas, activas o no, y no cambian con la busqueda")
    void conteos() {
        var antes = servicio.list(new PersonOverviewQuery(null, Set.of(), false, 0, 1)).porTipo();
        unaPersona("Ingrid", null, PersonType.ENGINEER, true);
        unaPersona("Iván", null, PersonType.ENGINEER, false);
        unaPersona("Sara", null, PersonType.SUPERVISOR, true);

        var despues = servicio.list(new PersonOverviewQuery("nadie se llama asi", Set.of(), false, 0, 1)).porTipo();

        assertThat(despues.get(PersonType.ENGINEER)).isEqualTo(antes.get(PersonType.ENGINEER) + 2);
        assertThat(despues.get(PersonType.SUPERVISOR)).isEqualTo(antes.get(PersonType.SUPERVISOR) + 1);
        assertThat(despues.get(PersonType.ADMIN)).isEqualTo(antes.get(PersonType.ADMIN));
        assertThat(despues).containsKey(PersonType.SUPER_ADMIN);
    }

    @Test
    @DisplayName("el correo es el principal; sin principal, el primero activo; sin activos, ninguno")
    void correo() {
        UUID conPrincipal = unaPersona("Ana", null, PersonType.SUPERVISOR, true);
        unCorreo(conPrincipal, "a@uno.co", true, false);
        unCorreo(conPrincipal, "z@principal.co", true, true);
        UUID sinPrincipal = unaPersona("Beto", null, PersonType.SUPERVISOR, true);
        unCorreo(sinPrincipal, "a@retirado.co", false, false);
        unCorreo(sinPrincipal, "b@activo.co", true, false);
        UUID sinActivos = unaPersona("Cata", null, PersonType.SUPERVISOR, true);
        unCorreo(sinActivos, "c@retirado.co", false, false);

        assertThat(buscar(Set.of(), 0, 15).filas()).extracting(PersonOverview.Row::correo)
                .containsExactly("z@principal.co", "b@activo.co", null);
    }

    @Test
    @DisplayName("cada persona con los clientes que supervisa hoy, por razon social y con su cargo")
    void clientesQueSupervisa() {
        UUID ana = unaPersona("Ana", null, PersonType.SUPERVISOR, true);
        UUID beto = unaPersona("Beto", null, PersonType.ENGINEER, true);
        // La Zeta con el identificador más bajo y la Clínica con el más alto: por identificador saldrían al revés.
        UUID zeta = unCliente("Zeta Laboratorio",
                UUID.fromString("00000000" + UUID.randomUUID().toString().substring(8)));
        UUID clinica = unCliente("Clínica Modelia",
                UUID.fromString("ffffffff" + UUID.randomUUID().toString().substring(8)));
        UUID viejo = unCliente("Antiguo Cliente");
        supervisa(ana, zeta, null, true);
        supervisa(ana, clinica, "Jefe de biomédica", true);
        // Relevada: ya no lo supervisa.
        supervisa(ana, viejo, "Coordinadora", false);

        List<PersonOverview.Row> filas = buscar(Set.of(), 0, 15).filas();

        assertThat(filas.get(0).clientes()).containsExactly(
                new SupervisedClient(clinica, "Clínica Modelia", "Jefe de biomédica"),
                new SupervisedClient(zeta, "Zeta Laboratorio", null));
        assertThat(filas.get(1).id()).isEqualTo(beto);
        assertThat(filas.get(1).clientes()).isEmpty();
    }

    @Test
    @DisplayName("sin poder leer clientes, las filas no dicen ninguno")
    void sinClientes() {
        UUID ana = unaPersona("Ana", null, PersonType.SUPERVISOR, true);
        supervisa(ana, unCliente("Zeta Laboratorio"), null, true);

        assertThat(servicio.list(new PersonOverviewQuery(apellido, Set.of(), false, 0, 15)).filas().getFirst()
                .clientes()).isNull();
    }
}
