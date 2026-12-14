package com.malphasos.malphasos.dataload.infrastructure.output.writer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.dataload.EjemplosDeCarga;
import com.malphasos.malphasos.dataload.UbicacionDelEjemplo;
import com.malphasos.malphasos.dataload.application.exception.DataLoadRejectedException;
import com.malphasos.malphasos.dataload.application.model.DataLoadFile;
import com.malphasos.malphasos.dataload.application.ports.input.DataLoadServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.person.application.ports.output.PersonPersistencePort;
import com.malphasos.malphasos.person.application.ports.output.PersonSignaturePersistencePort;
import com.malphasos.malphasos.person.domain.person.Person;
import com.malphasos.malphasos.person.domain.person.PersonSignature;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderPersistencePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * La carga completa del ejemplo contra PostgreSQL, en el orden decidido: el catálogo solo, la firma del
 * ingeniero guardada, y después catálogo, cliente e historial juntos. Todo en una transacción que se
 * deshace al terminar.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class HistoryLoadIntegrationTest {

    private static final byte[] FIRMA = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 42};

    @Autowired private DataLoadServicePort carga;
    @Autowired private ClientPersistencePort clientes;
    @Autowired private WorkOrderPersistencePort ordenes;
    @Autowired private ServiceReportPersistencePort reportes;
    @Autowired private PersonPersistencePort personas;
    @Autowired private PersonSignaturePersistencePort firmas;
    @Autowired private EquipmentTypePersistencePort tipos;
    @Autowired private JdbcTemplate jdbcTemplate;

    private static final DataLoadFile CATALOGO = EjemplosDeCarga.archivo(EjemplosDeCarga.CATALOGO);
    private static final DataLoadFile CLIENTE = EjemplosDeCarga.archivo(EjemplosDeCarga.CLIENTE);
    private static final DataLoadFile HISTORIAL = EjemplosDeCarga.archivo(EjemplosDeCarga.HISTORIAL);

    /** La ubicación del ejemplo, si otra clase la borró; el catálogo cargado; y la firma de su ingeniero. */
    @BeforeEach
    void elCatalogoYLaFirma() {
        UbicacionDelEjemplo.crear(jdbcTemplate);

        assertThat(carga.apply(List.of(CATALOGO)).errores()).isEmpty();
        firmas.save(ingeniero().getIdentificador(), new PersonSignature(FIRMA, LocalDateTime.of(2026, 11, 7, 9, 0)));
    }

    private Person ingeniero() {
        return personas.findAll().stream().filter(p -> p.getCedula().equals("1000000001")).findFirst().orElseThrow();
    }

    private static DataLoadFile historial(String de, String a) {
        String texto = EjemplosDeCarga.texto(EjemplosDeCarga.HISTORIAL);
        String cambiado = texto.replaceFirst(Pattern.quote(de), Matcher.quoteReplacement(a));
        assertThat(cambiado).describedAs("El ejemplo tiene que traer " + de).isNotEqualTo(texto);
        return new DataLoadFile("historial.json", cambiado.getBytes(StandardCharsets.UTF_8));
    }

    private List<WorkOrder> susOrdenes() {
        return ordenes.findByClient(clientes.findByDocumento("900000001-1").orElseThrow().getId()).stream()
                .sorted(Comparator.comparing(WorkOrder::getFechaMantenimiento)).toList();
    }

    private List<ServiceReport> deLaOrden(WorkOrder orden) {
        return reportes.findByWorkOrder(orden.getId()).stream()
                .sorted(Comparator.comparing(ServiceReport::getFinalizado)).toList();
    }

    @Test
    @DisplayName("las ordenes entran ejecutadas, con su documento congelado tarde y sin fecha de ejecucion")
    void lasOrdenes() {
        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, HISTORIAL)).errores()).isEmpty();

        assertThat(susOrdenes()).hasSize(2).allSatisfy(o -> {
            assertThat(o.getEstadoEjecucion()).isEqualTo(ExecutionState.EJECUTADA);
            assertThat(o.getIdIngeniero()).isEqualTo(ingeniero().getIdentificador());
            assertThat(o.getDocumento()).isNotNull();
            assertThat(o.isDocumentoTardio()).isTrue();
            assertThat(o.getDocumento().fechaEjecucion()).isNull();
        });
        assertThat(susOrdenes()).extracting(WorkOrder::getFechaMantenimiento)
                .containsExactly(LocalDate.of(2025, 3, 10), LocalDate.of(2025, 5, 2));
        assertThat(susOrdenes().getFirst().getDocumento().equipos()).hasSize(2);
    }

    @Test
    @DisplayName("los reportes entran cerrados en su dia, congelados tarde con la firma guardada del ingeniero")
    void losReportes() {
        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, HISTORIAL)).errores()).isEmpty();

        List<ServiceReport> primeros = deLaOrden(susOrdenes().getFirst());
        assertThat(primeros).extracting(ServiceReport::getFinalizado)
                .containsExactly(LocalDateTime.of(2025, 3, 10, 12, 0), LocalDateTime.of(2025, 3, 10, 15, 30));
        String huella = new DocumentImage(FIRMA, "image/png").huella();
        assertThat(primeros).allSatisfy(r -> {
            assertThat(r.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(r.isDocumentoTardio()).isTrue();
            assertThat(r.getDocumento().huellaFirmaIngeniero()).isEqualTo(huella);
        });
        assertThat(primeros.getFirst().getPasos()).hasSize(3);
        assertThat(primeros.getFirst().getDocumento().patrones()).extracting(p -> p.ficha().certificado())
                .describedAs("el 10 de marzo de 2025 el manómetro ya tenía su certificado de 2025").containsExactly("CAL-2025-014");
        // Siete: los cinco puntos de hoy y dos en los dos 300 anteriores (V74).
        assertThat(primeros.getFirst().getLecturas()).hasSize(7).extracting(VerificationReading::secuencia).containsOnly(1);
        assertThat(primeros.get(1).getLecturas()).hasSize(6).extracting(VerificationReading::secuencia)
                .containsExactlyInAnyOrder(1, 2, 3, 1, 2, 3);

        ServiceReport correctivo = deLaOrden(susOrdenes().get(1)).getFirst();
        assertThat(correctivo.getRecibe().nombre()).isEqualTo("Carlos Pérez");
        assertThat(correctivo.getPasos()).isEmpty();
    }

    @Test
    @DisplayName("cada patron que un reporte uso queda como patron de su verificacion, una vez, como hizo V60")
    void losPatronesDeCadaVerificacion() {
        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, HISTORIAL)).errores()).isEmpty();

        List<java.util.Map<String, Object>> usados = jdbcTemplate.queryForList("""
                SELECT DISTINCT (v ->> 'id')::uuid AS verificacion, (p ->> 'id')::uuid AS patron
                FROM reporte_servicio r, jsonb_array_elements(r.t_contenido -> 'verificaciones') v,
                     jsonb_array_elements(v -> 'patrones') p
                """);
        assertThat(usados).isNotEmpty();
        assertThat(jdbcTemplate.queryForList(
                        "SELECT k_id_verificacion AS verificacion, k_id_equipo_patron AS patron FROM patron_verificacion"))
                .containsExactlyInAnyOrderElementsOf(usados);
    }

    @Test
    @DisplayName("el informe lleva el certificado del patron que estaba vigente el dia del servicio")
    void elCertificadoDeEseDia() {
        DataLoadFile de2024 = historial("\"finalizado\": \"2025-03-10\"", "\"finalizado\": \"2024-06-01\"");

        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, de2024)).errores()).isEmpty();

        ServiceReport viejo = deLaOrden(susOrdenes().getFirst()).getFirst();
        assertThat(viejo.getDocumento().patrones()).singleElement().extracting(ReportDocument.Patron::ficha).satisfies(f -> {
            assertThat(f.certificado()).isEqualTo("CAL-2024-001");
            assertThat(f.vencimiento()).isEqualTo(LocalDate.of(2025, 2, 1));
            assertThat(f.fechaCalibracion()).isEqualTo(LocalDate.of(2024, 2, 1));
        });
    }

    /** El tensiometro de los puntos de hoy y de antes, sus dos 300 en su orden. */
    private List<VerificationPoint> losTrescientos(String nombreDelTipo) {
        EquipmentType tensiometro = tipos.findAll().stream().filter(t -> t.getNombre().equals(nombreDelTipo))
                .findFirst().orElseThrow();
        return tensiometro.getVerificaciones().getFirst().puntos().stream()
                .filter(p -> p.valor().compareTo(new BigDecimal("300")) == 0)
                .sorted(java.util.Comparator.comparingInt(VerificationPoint::orden)).toList();
    }

    /**
     * El catalogo del ejemplo con el tensiometro renombrado: en el {@code @BeforeEach} ya se cargo el del ejemplo, y
     * con otro nombre este tipo viene en el paquete y no estaba antes en MalphasOS.
     */
    private static DataLoadFile catalogoConElTipoNuevo() {
        String texto = EjemplosDeCarga.texto(EjemplosDeCarga.CATALOGO);
        String cambiado = texto.replaceFirst(Pattern.quote("\"nombre\": \"Tensiómetro análogo\""),
                "\"nombre\": \"Tensiómetro de esta carga\"");
        assertThat(cambiado).describedAs("El ejemplo tiene que traer el tensiometro").isNotEqualTo(texto);
        return new DataLoadFile("catalogo.json", cambiado.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("las dos lecturas del ejemplo en 300 van a los dos puntos 300 anteriores, en su orden, las dos la"
            + " numero 1 (V74)")
    void dosLecturasEnElMismoValor() {
        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, HISTORIAL)).errores()).isEmpty();

        List<VerificationPoint> trescientos = losTrescientos("Tensiómetro análogo");
        assertThat(trescientos).hasSize(2).noneMatch(VerificationPoint::estadoActivo);
        List<VerificationReading> lecturas = deLaOrden(susOrdenes().getFirst()).getFirst().getLecturas();
        assertThat(lecturas).extracting(VerificationReading::secuencia).containsOnly(1);
        // El reporte no guarda sus lecturas en el orden del archivo: se reconocen por lo que marco el equipo, 302 en
        // la primera lectura en 300 del ejemplo y 301 en la segunda.
        assertThat(lecturas).filteredOn(l -> l.valorEquipo().compareTo(new BigDecimal("302")) == 0)
                .extracting(VerificationReading::idPuntoVerificacion)
                .describedAs("la primera lectura en 300 va al primer punto 300").containsExactly(trescientos.get(0).id());
        assertThat(lecturas).filteredOn(l -> l.valorEquipo().compareTo(new BigDecimal("301")) == 0)
                .extracting(VerificationReading::idPuntoVerificacion)
                .describedAs("la segunda, al segundo").containsExactly(trescientos.get(1).id());
    }

    @Test
    @DisplayName("un valor que esta en puntos y en puntosAnteriores: la primera lectura va al punto de hoy, la"
            + " segunda al primero de antes (V74)")
    void primeroLosDeHoy() {
        // QA, 2026-12-14. El diseño dice que cada lectura busca primero en los puntos de hoy, en su orden, y luego en
        // los anteriores. Con valores distintos en las dos listas el orden de la búsqueda no se ve; aquí el 300 está
        // en las dos: el tensiómetro del paquete recorre hoy 300, 50, …, y conserva sus dos 300 de antes.
        String texto = new String(catalogoConElTipoNuevo().contenido(), StandardCharsets.UTF_8);
        String cambiado = texto.replaceFirst("\"puntos\": \\[\\s*50,", "\"puntos\": [300, 50,");
        assertThat(cambiado).describedAs("El ejemplo tiene que traer esos puntos").isNotEqualTo(texto);

        assertThat(carga.apply(List.of(new DataLoadFile("catalogo.json", cambiado.getBytes(StandardCharsets.UTF_8)),
                CLIENTE, HISTORIAL)).errores()).isEmpty();

        List<VerificationPoint> trescientos = losTrescientos("Tensiómetro de esta carga");
        assertThat(trescientos).extracting(VerificationPoint::estadoActivo).containsExactly(true, false, false);
        List<VerificationReading> lecturas = deLaOrden(susOrdenes().getFirst()).getFirst().getLecturas();
        assertThat(lecturas).filteredOn(l -> l.valorEquipo().compareTo(new BigDecimal("302")) == 0)
                .extracting(VerificationReading::idPuntoVerificacion)
                .describedAs("la primera lectura en 300 va al 300 de hoy").containsExactly(trescientos.get(0).id());
        assertThat(lecturas).filteredOn(l -> l.valorEquipo().compareTo(new BigDecimal("301")) == 0)
                .extracting(VerificationReading::idPuntoVerificacion)
                .describedAs("la segunda, al primero de antes").containsExactly(trescientos.get(1).id());
    }

    @Test
    @DisplayName("el tope de 100 puntos cuenta los de hoy, no los anteriores: 100 y dos de antes entran (V74)")
    void elTopeNoCuentaLosAnteriores() {
        // QA, 2026-12-14. El esquema pone maxItems 100 en puntos y ninguno en puntosAnteriores, y el dominio cuenta los
        // que se declaran; ninguna prueba cargaba un tipo con 100 de hoy más los de antes.
        String texto = new String(catalogoConElTipoNuevo().contenido(), StandardCharsets.UTF_8);
        String cien = java.util.stream.IntStream.rangeClosed(1, 100).mapToObj(String::valueOf)
                .collect(java.util.stream.Collectors.joining(", "));
        String cambiado = texto.replaceFirst("\"puntos\": \\[\\s*50,\\s*100,\\s*150,\\s*200,\\s*250\\s*\\]",
                "\"puntos\": [" + cien + "]");
        assertThat(cambiado).describedAs("El ejemplo tiene que traer esos puntos").isNotEqualTo(texto);

        assertThat(carga.apply(List.of(new DataLoadFile("catalogo.json", cambiado.getBytes(StandardCharsets.UTF_8))))
                .errores()).isEmpty();

        List<VerificationPoint> puntos = tipos.findAll().stream()
                .filter(t -> t.getNombre().equals("Tensiómetro de esta carga")).findFirst().orElseThrow()
                .getVerificaciones().getFirst().puntos();
        assertThat(puntos).hasSize(102);
        assertThat(puntos).filteredOn(VerificationPoint::estadoActivo).hasSize(100);
    }

    @Test
    @DisplayName("una lectura de mas en un valor de un tipo que ya estaba en MalphasOS manda a declarar el punto en"
            + " el catalogo (2026-12-14)")
    void unaLecturaDeMasEnUnTipoQueYaEstaba() {
        // El @BeforeEach ya cargo el catalogo: el tensiometro es de antes, y el paquete no cambia sus puntos.
        DataLoadFile dosEn50 = historial("\"punto\": 100,", "\"punto\": 50,");

        assertThatThrownBy(() -> carga.apply(List.of(CATALOGO, CLIENTE, dosEn50)))
                .isInstanceOfSatisfying(DataLoadRejectedException.class, e -> {
                    assertThat(e.problema().ruta()).isEqualTo("/ordenes/0/reportes/0/verificaciones/0/lecturas/1/punto");
                    assertThat(e.problema().mensaje()).contains("más lecturas en el punto 50")
                            .contains("ya está en MalphasOS").contains("en el catálogo")
                            .doesNotContain("puntosAnteriores");
                });
    }

    @Test
    @DisplayName("una lectura de mas en un valor de un tipo que viene en el paquete manda a puntosAnteriores (V74)")
    void unaLecturaDeMasEnUnTipoDelPaquete() {
        // Una tercera lectura en 300: el ejemplo trae dos puntos 300 y dos lecturas en ellos.
        DataLoadFile tresEn300 = historial("\"punto\": 250,", "\"punto\": 300,");

        assertThatThrownBy(() -> carga.apply(List.of(catalogoConElTipoNuevo(), CLIENTE, tresEn300)))
                .isInstanceOfSatisfying(DataLoadRejectedException.class, e -> {
                    assertThat(e.problema().ruta()).isEqualTo("/ordenes/0/reportes/0/verificaciones/0/lecturas/6/punto");
                    assertThat(e.problema().mensaje()).contains("más lecturas en el punto 300")
                            .contains("puntosAnteriores").doesNotContain("ya está en MalphasOS");
                });
    }

    @Test
    @DisplayName("una lectura en un punto que la verificacion de un tipo que ya estaba no tiene rechaza la carga, en su"
            + " campo, y manda al catalogo")
    void enUnPuntoQueNoEsta() {
        DataLoadFile en999 = historial("\"punto\": 50,", "\"punto\": 999,");

        assertThatThrownBy(() -> carga.apply(List.of(CATALOGO, CLIENTE, en999)))
                .isInstanceOfSatisfying(DataLoadRejectedException.class, e -> {
                    assertThat(e.problema().ruta()).isEqualTo("/ordenes/0/reportes/0/verificaciones/0/lecturas/0/punto");
                    assertThat(e.problema().mensaje()).contains("999").contains("ya está en MalphasOS")
                            .contains("en el catálogo");
                });
    }

    @Test
    @DisplayName("una lectura en un punto que la verificacion de un tipo del paquete no tiene manda a puntosAnteriores")
    void enUnPuntoQueNoEstaEnUnTipoDelPaquete() {
        DataLoadFile en999 = historial("\"punto\": 50,", "\"punto\": 999,");

        assertThatThrownBy(() -> carga.apply(List.of(catalogoConElTipoNuevo(), CLIENTE, en999)))
                .isInstanceOfSatisfying(DataLoadRejectedException.class, e -> {
                    assertThat(e.problema().ruta()).isEqualTo("/ordenes/0/reportes/0/verificaciones/0/lecturas/0/punto");
                    assertThat(e.problema().mensaje()).contains("999").contains("puntosAnteriores")
                            .doesNotContain("ya está en MalphasOS");
                });
    }

    @Test
    @DisplayName("la orden entra con su supervisor, y sus informes imprimen solo a ese; sin el, ninguno (V63)")
    void elSupervisorDeLaOrden() {
        assertThat(carga.apply(List.of(CATALOGO, CLIENTE, HISTORIAL)).errores()).isEmpty();
        UUID laura = personas.findAll().stream().filter(p -> p.getCedula().equals("1000000002")).findFirst()
                .orElseThrow().getIdentificador();

        WorkOrder conSupervisor = susOrdenes().getFirst();
        assertThat(conSupervisor.getIdSupervisor()).isEqualTo(laura);
        assertThat(deLaOrden(conSupervisor)).allSatisfy(r ->
                assertThat(r.getDocumento().cliente().responsables()).containsExactly("Laura Díaz"));

        // La segunda no lo trae: no se pone ninguno, aunque el cliente tenga uno, porque la carga no lo dijo.
        WorkOrder sinSupervisor = susOrdenes().get(1);
        assertThat(sinSupervisor.getIdSupervisor()).isNull();
        assertThat(deLaOrden(sinSupervisor)).allSatisfy(r ->
                assertThat(r.getDocumento().cliente().responsables()).isEmpty());
    }

    @Test
    @DisplayName("el supervisor de una orden tiene que ser de los de su cliente, y se dice en su campo")
    void supervisorAjeno() {
        DataLoadFile ajeno = historial("\"supervisor\": \"per-sup-1\"", "\"supervisor\": \"per-ing-1\"");

        assertThat(carga.validate(List.of(CATALOGO, CLIENTE, ajeno)).errores())
                .anySatisfy(problema -> {
                    assertThat(problema.ruta()).isEqualTo("/ordenes/0/supervisor");
                    assertThat(problema.mensaje()).contains("per-ing-1").contains("supervisores del cliente");
                });
    }
}
