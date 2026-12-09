package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentCatalogOverviewServicePort;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * El listado de tipos de equipo y los conteos del catálogo (2026-12-04), contra PostgreSQL real.
 *
 * <p>La base de pruebas la comparten otras clases y puede traer tipos suyos: cada prueba busca por una
 * marca propia en el nombre, y los conteos se comparan contra los de antes.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EquipmentCatalogOverviewIntegrationTest {

    @Autowired private EquipmentCatalogOverviewServicePort servicio;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final String marca = "Q" + Long.toString(Math.floorMod(System.nanoTime(), 2_000_000_000L), 36);
    private final List<UUID> tipos = new ArrayList<>();
    private final List<UUID> marcas = new ArrayList<>();
    private final List<UUID> fabricantes = new ArrayList<>();
    private final List<UUID> protocolos = new ArrayList<>();

    @AfterEach
    void limpiar() {
        for (UUID tipo : tipos) {
            jdbcTemplate.update(
                    "DELETE FROM modelo WHERE k_id_equipo IN (SELECT k_id_equipo FROM equipo WHERE k_id_tipo_equipo = ?)",
                    tipo);
            jdbcTemplate.update("DELETE FROM equipo WHERE k_id_tipo_equipo = ?", tipo);
            jdbcTemplate.update("DELETE FROM verificacion_tipo_equipo WHERE k_id_tipo_equipo = ?", tipo);
            jdbcTemplate.update("DELETE FROM protocolo_tipo_equipo WHERE k_id_tipo_equipo = ?", tipo);
            jdbcTemplate.update("DELETE FROM tipo_equipo WHERE k_id_tipo_equipo = ?", tipo);
        }
        protocolos.forEach(p -> jdbcTemplate.update("DELETE FROM protocolo WHERE k_id_protocolo = ?", p));
        marcas.forEach(m -> jdbcTemplate.update("DELETE FROM marca WHERE k_id_marca = ?", m));
        fabricantes.forEach(f -> jdbcTemplate.update("DELETE FROM fabricante WHERE k_id_fabricante = ?", f));
    }

    private UUID unTipo(String nombre, String tecnologia, boolean activo) {
        return unTipo(nombre, tecnologia, activo, UUID.randomUUID());
    }

    private UUID unTipo(String nombre, String tecnologia, boolean activo, UUID tipo) {
        jdbcTemplate.update(
                """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante, b_estado_activo)
                VALUES (?, ?, 'Definicion', 'Cuidado', ?, ?)
                """,
                tipo, nombre + " " + marca, tecnologia, activo);
        tipos.add(tipo);
        return tipo;
    }

    /** Una verificación de la magnitud dada, con la primera unidad sembrada de esa magnitud. */
    private void seVerificaEn(UUID tipo, String magnitud, boolean activa) {
        UUID unidad = jdbcTemplate.queryForObject(
                """
                SELECT u.k_id_unidad_medida FROM unidad_medida u JOIN magnitud m USING (k_id_magnitud)
                WHERE m.n_nombre_magnitud = ? LIMIT 1
                """,
                UUID.class, magnitud);
        jdbcTemplate.update(
                """
                INSERT INTO verificacion_tipo_equipo (k_id_verificacion, k_id_tipo_equipo, k_id_unidad_medida,
                                                      n_modalidad_verificacion, b_estado_activo)
                VALUES (?, ?, ?, 'patron_equipo_variable', ?)
                """,
                UUID.randomUUID(), tipo, unidad, activa);
    }

    private void unModelo(UUID tipo, String nombre, boolean activo) {
        UUID marcaId = jdbcTemplate.queryForList(
                "SELECT k_id_marca FROM equipo WHERE k_id_tipo_equipo = ?", UUID.class, tipo).stream()
                .findFirst()
                .orElse(null);
        UUID equipo;
        if (marcaId == null) {
            marcaId = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)",
                    marcaId, "Marca " + UUID.randomUUID().toString().substring(0, 8));
            marcas.add(marcaId);
            equipo = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                    equipo, tipo, marcaId);
        } else {
            equipo = jdbcTemplate.queryForObject(
                    "SELECT k_id_equipo FROM equipo WHERE k_id_tipo_equipo = ?", UUID.class, tipo);
        }
        UUID fabricante = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, "Fab " + UUID.randomUUID().toString().substring(0, 8));
        fabricantes.add(fabricante);
        jdbcTemplate.update(
                """
                INSERT INTO modelo (k_id_modelo, k_id_fabricante, k_id_equipo, n_nombre_modelo, b_estado_activo)
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), fabricante, equipo, nombre, activo);
    }

    private void unProtocolo(UUID tipo, String nombre, int prioridad, boolean vigente) {
        UUID protocolo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO protocolo (k_id_protocolo, n_nombre, n_clave, t_descripcion) VALUES (?, ?, ?, 'Texto')",
                protocolo, nombre, protocolo.toString());
        protocolos.add(protocolo);
        jdbcTemplate.update(
                """
                INSERT INTO protocolo_tipo_equipo (k_id_tipo_equipo, k_id_protocolo, i_prioridad, b_estado_activo)
                VALUES (?, ?, ?, ?)
                """,
                tipo, protocolo, prioridad, vigente);
    }

    private EquipmentTypeOverview buscar(boolean descendente, int pagina, int tamano) {
        return servicio.listTypes(new EquipmentTypeOverviewQuery(marca, descendente, pagina, tamano));
    }

    private static List<String> nombres(EquipmentTypeOverview listado) {
        return listado.filas().stream().map(fila -> fila.tipo().getNombre().split(" ")[0]).toList();
    }

    @Test
    @DisplayName("por nombre sin mayusculas ni tildes, en los dos sentidos, y por paginas con el total de la busqueda")
    void ordenYPaginas() {
        // Los identificadores van al revés del nombre: si se ordenara por identificador, saldría al revés.
        unTipo("zeta", "Digital", true, UUID.fromString("00000000" + UUID.randomUUID().toString().substring(8)));
        unTipo("Óxido", "Digital", true, UUID.fromString("44444444" + UUID.randomUUID().toString().substring(8)));
        unTipo("Balanza", "Digital", false, UUID.fromString("88888888" + UUID.randomUUID().toString().substring(8)));
        unTipo("autoclave", "Vapor", true, UUID.fromString("ffffffff" + UUID.randomUUID().toString().substring(8)));

        assertThat(nombres(buscar(false, 0, 3))).containsExactly("autoclave", "Balanza", "Óxido");
        assertThat(nombres(buscar(false, 1, 3))).containsExactly("zeta");
        assertThat(nombres(buscar(true, 0, 3))).containsExactly("zeta", "Óxido", "Balanza");
        assertThat(buscar(false, 1, 3).total()).isEqualTo(4);
    }

    @Test
    @DisplayName("cada palabra puede caer en el nombre, la tecnologia o una magnitud que se le verifica hoy")
    void busqueda() {
        UUID termo = unTipo("Termohigrómetro", "Digital", true);
        seVerificaEn(termo, "Temperatura", true);
        UUID nevera = unTipo("Nevera", "Compresión", true);
        seVerificaEn(nevera, "Temperatura", true);
        UUID balanza = unTipo("Balanza", "Digital", true);
        // Retirada: ya no se le verifica la temperatura.
        seVerificaEn(balanza, "Temperatura", false);

        assertThat(servicio.listTypes(new EquipmentTypeOverviewQuery("TEMPERATURA " + marca, false, 0, 15)).filas())
                .extracting(fila -> fila.tipo().getId()).containsExactlyInAnyOrder(termo, nevera);
        assertThat(servicio.listTypes(new EquipmentTypeOverviewQuery(marca + " digital termo", false, 0, 15))
                .filas()).extracting(fila -> fila.tipo().getId()).containsExactly(termo);
        assertThat(servicio.listTypes(new EquipmentTypeOverviewQuery(marca + " compresion", false, 0, 15))
                .filas()).extracting(fila -> fila.tipo().getId()).containsExactly(nevera);
        // Lo que se escribe es texto, no un patrón.
        assertThat(servicio.listTypes(new EquipmentTypeOverviewQuery(marca + "%", false, 0, 15)).total()).isZero();
    }

    @Test
    @DisplayName("cada tipo entero, con sus verificaciones activas, sus modelos vigentes y su protocolo")
    void loDeCadaTipo() {
        UUID termo = unTipo("Termohigrómetro", "Digital", true);
        seVerificaEn(termo, "Temperatura", true);
        unModelo(termo, "TH-1", true);
        unModelo(termo, "TH-2", true);
        unModelo(termo, "TH-0", false);
        unProtocolo(termo, "Limpieza", 2, true);
        unProtocolo(termo, "Inspección visual", 1, true);
        unProtocolo(termo, "Retirado", 3, false);
        unTipo("Balanza", "Digital", true);

        List<EquipmentTypeOverview.Row> filas = buscar(false, 0, 15).filas();

        EquipmentTypeOverview.Row balanza = filas.get(0);
        assertThat(balanza.modelos()).isZero();
        assertThat(balanza.pasos()).isZero();
        assertThat(balanza.primerPaso()).isNull();
        EquipmentTypeOverview.Row termometro = filas.get(1);
        assertThat(termometro.tipo().getId()).isEqualTo(termo);
        assertThat(termometro.tipo().verificacionesActivas()).hasSize(1);
        assertThat(termometro.modelos()).isEqualTo(2);
        assertThat(termometro.pasos()).isEqualTo(2);
        assertThat(termometro.primerPaso()).isEqualTo("Inspección visual");
    }

    @Test
    @DisplayName("los conteos de las pestanas cuentan solo lo vigente")
    void conteos() {
        CatalogCounts antes = servicio.counts();
        UUID termo = unTipo("Termohigrómetro", "Digital", true);
        unTipo("Balanza", "Digital", false);
        unModelo(termo, "TH-1", true);
        unModelo(termo, "TH-0", false);
        unProtocolo(termo, "Limpieza", 1, true);

        CatalogCounts despues = servicio.counts();

        assertThat(despues.tipos()).isEqualTo(antes.tipos() + 1);
        assertThat(despues.modelos()).isEqualTo(antes.modelos() + 1);
        assertThat(despues.equipos()).isEqualTo(antes.equipos() + 1);
        assertThat(despues.marcas()).isEqualTo(antes.marcas() + 1);
        assertThat(despues.fabricantes()).isEqualTo(antes.fabricantes() + 2);
        assertThat(despues.protocolos()).isEqualTo(antes.protocolos() + 1);
        assertThat(despues.patrones()).isEqualTo(antes.patrones());
    }

    /** Un equipo del catálogo: el tipo dado de una marca nueva con ese nombre. */
    private UUID unEquipo(UUID tipo, String nombreMarca, boolean activo) {
        UUID marcaId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)",
                marcaId, nombreMarca + " " + UUID.randomUUID().toString().substring(0, 6));
        marcas.add(marcaId);
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca, b_estado_activo) VALUES (?, ?, ?, ?)",
                equipo, tipo, marcaId, activo);
        return equipo;
    }

    private CatalogEquipmentOverview equipos(String texto, boolean descendente, int pagina, int tamano) {
        return servicio.listEquipments(new CatalogEquipmentOverviewQuery(texto, descendente, pagina, tamano));
    }

    private static List<String> tipoYMarca(CatalogEquipmentOverview listado) {
        return listado.filas().stream()
                .map(fila -> fila.tipo().split(" ")[0] + "/" + fila.marca().split(" ")[0])
                .toList();
    }

    @Test
    @DisplayName("equipos del catalogo con sus nombres, por tipo y luego marca, en los dos sentidos y por paginas")
    void equiposOrdenYPaginas() {
        UUID autoclave = unTipo("Autoclave", "Vapor", true);
        UUID balanza = unTipo("Balanza", "Digital", true);
        unEquipo(balanza, "Beta", true);
        unEquipo(autoclave, "Zeta", false);
        UUID alfa = unEquipo(autoclave, "Álfa", true);

        CatalogEquipmentOverview primera = equipos(marca, false, 0, 2);

        assertThat(tipoYMarca(primera)).containsExactly("Autoclave/Álfa", "Autoclave/Zeta");
        assertThat(tipoYMarca(equipos(marca, false, 1, 2))).containsExactly("Balanza/Beta");
        assertThat(tipoYMarca(equipos(marca, true, 0, 3)))
                .containsExactly("Balanza/Beta", "Autoclave/Zeta", "Autoclave/Álfa");
        assertThat(primera.total()).isEqualTo(3);
        assertThat(primera.filas().get(0).id()).isEqualTo(alfa);
        assertThat(primera.filas().get(0).idTipoEquipo()).isEqualTo(autoclave);
        // Los retirados también se listan, y dicen que lo están.
        assertThat(primera.filas().get(1).estadoActivo()).isFalse();
    }

    @Test
    @DisplayName("cada palabra buscada puede caer en el tipo o en la marca, sin tildes ni mayusculas")
    void equiposBusqueda() {
        UUID autoclave = unTipo("Autoclave", "Vapor", true);
        UUID balanza = unTipo("Balanza", "Digital", true);
        unEquipo(autoclave, "Zeta", true);
        unEquipo(autoclave, "Álfa", true);
        unEquipo(balanza, "Alfa", true);

        assertThat(tipoYMarca(equipos(marca + " ALFA", false, 0, 15)))
                .containsExactly("Autoclave/Álfa", "Balanza/Alfa");
        assertThat(tipoYMarca(equipos("autoclave alfa " + marca, false, 0, 15))).containsExactly("Autoclave/Álfa");
        assertThat(equipos(marca + "%", false, 0, 15).total()).isZero();
    }

    /** Un modelo del equipo dado, de un fabricante nuevo con ese nombre. */
    private UUID unModeloDe(UUID equipo, String nombre, String nombreFabricante, String invima, boolean activo) {
        UUID fabricante = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, nombreFabricante + " " + UUID.randomUUID().toString().substring(0, 6));
        fabricantes.add(fabricante);
        UUID modelo = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO modelo (k_id_modelo, k_id_fabricante, k_id_equipo, n_nombre_modelo, n_invima, b_estado_activo)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                modelo, fabricante, equipo, nombre + " " + marca, invima, activo);
        return modelo;
    }

    private CatalogModelOverview modelos(String texto, boolean descendente, int pagina, int tamano) {
        return servicio.listModels(new CatalogModelOverviewQuery(texto, descendente, pagina, tamano));
    }

    private static List<String> nombresDeModelo(CatalogModelOverview listado) {
        return listado.filas().stream().map(fila -> fila.nombre().split(" ")[0]).toList();
    }

    @Test
    @DisplayName("modelos con su tipo, marca y fabricante por nombre, por nombre en los dos sentidos y por paginas")
    void modelosOrdenYPaginas() {
        UUID tensiometro = unEquipo(unTipo("Tensiómetro", "Digital", true), "Welch", true);
        UUID connex = unModeloDe(tensiometro, "Connex", "Hillrom", "INV-77", true);
        unModeloDe(tensiometro, "zeta", "Omron", null, false);
        unModeloDe(tensiometro, "Ámbar", "Omron", null, true);

        CatalogModelOverview primera = modelos(marca, false, 0, 2);

        assertThat(nombresDeModelo(primera)).containsExactly("Ámbar", "Connex");
        assertThat(nombresDeModelo(modelos(marca, false, 1, 2))).containsExactly("zeta");
        assertThat(nombresDeModelo(modelos(marca, true, 0, 3))).containsExactly("zeta", "Connex", "Ámbar");
        assertThat(primera.total()).isEqualTo(3);

        CatalogModelOverview.Row fila = primera.filas().get(1);
        assertThat(fila.id()).isEqualTo(connex);
        assertThat(fila.idEquipo()).isEqualTo(tensiometro);
        assertThat(fila.tipo()).startsWith("Tensiómetro");
        assertThat(fila.marca()).startsWith("Welch");
        assertThat(fila.fabricante()).startsWith("Hillrom");
        assertThat(fila.invima()).isEqualTo("INV-77");
        // Los retirados también se listan, y dicen que lo están.
        assertThat(modelos(marca, true, 0, 1).filas().get(0).estadoActivo()).isFalse();
    }

    @Test
    @DisplayName("cada palabra buscada puede caer en el nombre, el tipo, la marca, el fabricante o el INVIMA")
    void modelosBusqueda() {
        UUID tensiometro = unEquipo(unTipo("Tensiómetro", "Digital", true), "Welch", true);
        UUID balanza = unEquipo(unTipo("Balanza", "Digital", true), "Ohaus", true);
        unModeloDe(tensiometro, "Connex", "Hillrom", "INV-77", true);
        unModeloDe(balanza, "Scout", "Ohaus", null, true);

        assertThat(nombresDeModelo(modelos(marca + " TENSIOMETRO", false, 0, 15))).containsExactly("Connex");
        assertThat(nombresDeModelo(modelos(marca + " ohaus", false, 0, 15))).containsExactly("Scout");
        assertThat(nombresDeModelo(modelos(marca + " hillrom welch", false, 0, 15))).containsExactly("Connex");
        assertThat(nombresDeModelo(modelos(marca + " inv-77", false, 0, 15))).containsExactly("Connex");
        assertThat(modelos(marca + "%", false, 0, 15).total()).isZero();
    }

    @Test
    @DisplayName("los tipos se filtran por tecnologia, por tener o no verificacion y protocolo, y por activos o retirados (2026-12-06)")
    void tiposFiltros() {
        UUID completo = unTipo("Autoclave", "Vapor", true);
        seVerificaEn(completo, "Temperatura", true);
        unProtocolo(completo, "Limpieza", 1, true);
        UUID sinProtocolo = unTipo("Balanza", "Digital", true);
        seVerificaEn(sinProtocolo, "Masa", true);
        // Un protocolo retirado no cuenta como protocolo.
        unProtocolo(sinProtocolo, "Viejo", 1, false);
        UUID sinNada = unTipo("Camilla", "Mecánica", true);
        UUID retirado = unTipo("Doppler", "Digital", false);

        java.util.function.Function<EquipmentTypeOverviewQuery, List<String>> tipos =
                consulta -> nombres(servicio.listTypes(consulta));

        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, "Digital", null, null, null, 0, 15)))
                .containsExactly("Balanza", "Doppler");
        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, null, true, null, false, 0, 15)))
                .containsExactly("Autoclave", "Balanza");
        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, null, false, null, false, 0, 15)))
                .containsExactly("Camilla");
        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, null, null, false, false, 0, 15)))
                .containsExactly("Balanza", "Camilla");
        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, null, null, true, null, 0, 15)))
                .containsExactly("Autoclave");
        assertThat(tipos.apply(new EquipmentTypeOverviewQuery(marca, false, null, null, null, true, 0, 15)))
                .containsExactly("Doppler");
        assertThat(servicio.listTypes(new EquipmentTypeOverviewQuery(marca, false, null, null, null, false, 0, 15))
                .total()).isEqualTo(3);
        assertThat(List.of(completo, sinProtocolo, sinNada, retirado)).hasSize(4);
    }

    @Test
    @DisplayName("los equipos del catalogo se filtran por tipo, por marca y por activos o retirados (2026-12-06)")
    void equiposFiltros() {
        UUID autoclave = unTipo("Autoclave", "Vapor", true);
        UUID balanza = unTipo("Balanza", "Digital", true);
        UUID alfa = unEquipo(autoclave, "Alfa", true);
        unEquipo(autoclave, "Zeta", false);
        unEquipo(balanza, "Beta", true);
        UUID marcaAlfa = jdbcTemplate.queryForObject("SELECT k_id_marca FROM equipo WHERE k_id_equipo = ?",
                UUID.class, alfa);

        assertThat(tipoYMarca(servicio.listEquipments(
                new CatalogEquipmentOverviewQuery(marca, false, autoclave, null, null, 0, 15))))
                .containsExactly("Autoclave/Alfa", "Autoclave/Zeta");
        assertThat(tipoYMarca(servicio.listEquipments(
                new CatalogEquipmentOverviewQuery(marca, false, autoclave, null, false, 0, 15))))
                .containsExactly("Autoclave/Alfa");
        assertThat(tipoYMarca(servicio.listEquipments(
                new CatalogEquipmentOverviewQuery(marca, false, null, null, true, 0, 15))))
                .containsExactly("Autoclave/Zeta");
        assertThat(tipoYMarca(servicio.listEquipments(
                new CatalogEquipmentOverviewQuery(marca, false, null, marcaAlfa, null, 0, 15))))
                .containsExactly("Autoclave/Alfa");
    }

    @Test
    @DisplayName("los modelos se filtran por tipo, marca, fabricante, INVIMA y activos o retirados (2026-12-06)")
    void modelosFiltros() {
        UUID tensiometro = unTipo("Tensiómetro", "Digital", true);
        UUID welch = unEquipo(tensiometro, "Welch", true);
        UUID balanza = unTipo("Balanza", "Digital", true);
        UUID ohaus = unEquipo(balanza, "Ohaus", true);
        UUID connex = unModeloDe(welch, "Connex", "Hillrom", "INV-77", true);
        unModeloDe(welch, "Vacío", "Hillrom", "  ", true);
        unModeloDe(ohaus, "Scout", "Ohaus", null, true);
        unModeloDe(ohaus, "Viejo", "Ohaus", "INV-1", false);
        UUID hillrom = jdbcTemplate.queryForObject("SELECT k_id_fabricante FROM modelo WHERE k_id_modelo = ?",
                UUID.class, connex);
        UUID marcaWelch = jdbcTemplate.queryForObject("SELECT k_id_marca FROM equipo WHERE k_id_equipo = ?",
                UUID.class, welch);

        java.util.function.Function<CatalogModelOverviewQuery, List<String>> modelos =
                consulta -> nombresDeModelo(servicio.listModels(consulta));

        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, balanza, null, null, null, null, 0, 15)))
                .containsExactly("Scout", "Viejo");
        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, null, marcaWelch, null, null, null, 0, 15)))
                .containsExactly("Connex", "Vacío");
        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, null, null, hillrom, null, null, 0, 15)))
                .containsExactly("Connex");
        // Un registro en blanco no es un registro.
        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, null, null, null, false, false, 0, 15)))
                .containsExactly("Scout", "Vacío");
        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, null, null, null, true, null, 0, 15)))
                .containsExactly("Connex", "Viejo");
        assertThat(modelos.apply(new CatalogModelOverviewQuery(marca, false, null, null, null, null, true, 0, 15)))
                .containsExactly("Viejo");
    }
}
