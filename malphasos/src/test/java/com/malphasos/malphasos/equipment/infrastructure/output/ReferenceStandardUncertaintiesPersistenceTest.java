package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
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
import org.springframework.test.context.jdbc.Sql;

/**
 * Las incertidumbres del certificado contra PostgreSQL real (V70): ida y vuelta, reemplazo entero, y que
 * cambiar el certificado las borre de la base y no solo del objeto.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {"DELETE FROM incertidumbre_patron", "DELETE FROM lectura_certificado",
            "DELETE FROM certificado_anterior_patron", "DELETE FROM equipo_patron", "DELETE FROM archivo_certificado"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReferenceStandardUncertaintiesPersistenceTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);

    @Autowired private ReferenceStandardPersistenceAdapter almacen;
    @Autowired private JdbcTemplate jdbc;

    private UUID gramo;
    private UUID kilo;

    @BeforeEach
    void dosUnidades() {
        List<UUID> unidades = jdbc.queryForList("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 2", UUID.class);
        gramo = unidades.get(0);
        kilo = unidades.get(1);
    }

    private static StandardUncertainty u(UUID unidad, String incertidumbre, String k) {
        return new StandardUncertainty(unidad, new BigDecimal(incertidumbre).setScale(6), new BigDecimal(k).setScale(2));
    }

    private ReferenceStandard guardado() {
        ReferenceStandard patron = ReferenceStandard.create(
                "Juego de pesas", "Kern", "SN-" + System.nanoTime(), "CAL-1", VENCE, ReferenceStandardSheet.VACIA);

        return almacen.save(patron);
    }

    private int filas(UUID patron) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM incertidumbre_patron WHERE k_id_equipo_patron = ?", Integer.class, patron);
    }

    @Test
    @DisplayName("un patrón sin incertidumbres se lee sin ninguna")
    void sinIncertidumbres() {
        ReferenceStandard patron = guardado();

        assertThat(almacen.findById(patron.getId()).orElseThrow().getIncertidumbres()).isEmpty();
    }

    @Test
    @DisplayName("ida y vuelta, por búsqueda por identificador y en el listado, con la escala de la base")
    void idaYVuelta() {
        ReferenceStandard patron = guardado();
        patron.declareUncertainties(List.of(u(gramo, "0.0005", "2"), u(kilo, "0.3", "2.05")));
        almacen.save(patron);

        assertThat(almacen.findById(patron.getId()).orElseThrow().getIncertidumbres())
                .containsExactlyInAnyOrder(u(gramo, "0.0005", "2"), u(kilo, "0.3", "2.05"));
        assertThat(almacen.findAll()).filteredOn(p -> p.getId().equals(patron.getId())).singleElement()
                .satisfies(p -> assertThat(p.getIncertidumbres()).hasSize(2));
    }

    @Test
    @DisplayName("las incertidumbres de un patrón no se mezclan con las de otro, ni en el listado")
    void noSeMezclan() {
        ReferenceStandard uno = guardado();
        ReferenceStandard otro = guardado();
        uno.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        otro.declareUncertainties(List.of(u(kilo, "0.2", "2")));
        almacen.save(uno);
        almacen.save(otro);

        assertThat(almacen.findById(uno.getId()).orElseThrow().getIncertidumbres())
                .containsExactly(u(gramo, "0.1", "2"));
        assertThat(almacen.findAll()).filteredOn(p -> p.getId().equals(otro.getId())).singleElement()
                .satisfies(p -> assertThat(p.getIncertidumbres()).containsExactly(u(kilo, "0.2", "2")));
    }

    @Test
    @DisplayName("guardar de nuevo reemplaza el conjunto, aun con la misma unidad y otro valor")
    void reemplazo() {
        ReferenceStandard patron = guardado();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2"), u(kilo, "0.2", "2")));
        almacen.save(patron);

        patron.declareUncertainties(List.of(u(gramo, "0.15", "2")));
        almacen.save(patron);

        assertThat(almacen.findById(patron.getId()).orElseThrow().getIncertidumbres())
                .containsExactly(u(gramo, "0.15", "2"));
        assertThat(filas(patron.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("una lista vacía las quita de la base")
    void vaciar() {
        ReferenceStandard patron = guardado();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        almacen.save(patron);

        patron.declareUncertainties(List.of());
        almacen.save(patron);

        assertThat(filas(patron.getId())).isZero();
    }

    @Test
    @DisplayName("cambiar el número del certificado las borra de la base, no solo del objeto")
    void cambiarElCertificado() {
        ReferenceStandard patron = guardado();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        almacen.save(patron);

        ReferenceStandard leido = almacen.findById(patron.getId()).orElseThrow();
        leido.update("Juego de pesas", "Kern", leido.getSerie(), "CAL-2", VENCE, ReferenceStandardSheet.VACIA);
        almacen.save(leido);

        assertThat(filas(patron.getId())).isZero();
        assertThat(almacen.findById(patron.getId()).orElseThrow().getIncertidumbres()).isEmpty();
    }

    @Test
    @DisplayName("retirar el patrón conserva sus incertidumbres: lo retirado se queda")
    void retirar() {
        ReferenceStandard patron = guardado();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        almacen.save(patron);

        ReferenceStandard leido = almacen.findById(patron.getId()).orElseThrow();
        leido.deactivate();
        almacen.save(leido);

        assertThat(almacen.findById(patron.getId()).orElseThrow().getIncertidumbres()).hasSize(1);
    }
}
