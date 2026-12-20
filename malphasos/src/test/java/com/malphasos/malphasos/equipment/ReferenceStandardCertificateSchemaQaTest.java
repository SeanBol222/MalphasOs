package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.infrastructure.output.MetrologyCatalogPersistenceAdapter;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que V77 y el catálogo de unidades sostienen y la batería no vigilaba (QA, segunda ronda completa, 2026-12-20):
 * un archivo sin contenido, un certificado anterior sin vencimiento o sin número, y que a la IA solo se le ofrecen
 * las unidades vigentes. Contra PostgreSQL real; todo se deshace al terminar.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ReferenceStandardCertificateSchemaQaTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MetrologyCatalogPersistenceAdapter metrologia;

    private static Timestamp ahora() {
        return Timestamp.from(Instant.now());
    }

    @Test
    @DisplayName("un archivo sin contenido no entra")
    void archivoSinContenido() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO archivo_certificado (k_huella, b_contenido,"
                + " n_nombre_archivo, i_paginas, i_tamano_bytes, f_subido) VALUES (?, NULL, 'c.pdf', 1, 3, ?)",
                "d".repeat(64), ahora())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un certificado anterior sin vencimiento no entra")
    void anteriorSinVencimiento() {
        UUID patron = UUID.randomUUID();
        jdbc.update("INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                + " f_vencimiento_certificado, b_estado_activo) VALUES (?, 'Termómetro', ?, 'C-1', ?, true)",
                patron, "QA-" + System.nanoTime(), LocalDate.of(2027, 1, 31));

        assertThatThrownBy(() -> jdbc.update("INSERT INTO certificado_anterior_patron (k_id_certificado_anterior,"
                + " k_id_equipo_patron, n_certificado, f_vencimiento, f_reemplazado) VALUES (?, ?, 'C-0', NULL, ?)",
                UUID.randomUUID(), patron, ahora())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un certificado anterior sin número, o en blanco, no se construye")
    void anteriorSinNumero() {
        for (String numero : new String[] {null, "", "   "}) {
            assertThatThrownBy(() -> new PreviousCertificate(UUID.randomUUID(), UUID.randomUUID(), numero, null,
                    null, LocalDate.of(2026, 1, 31), null, Instant.now()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("a la IA solo se le ofrecen las unidades vigentes del catálogo")
    void soloLasVigentes() {
        UUID unidad = jdbc.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida WHERE b_estado_activo"
                + " ORDER BY n_simbolo_unidad LIMIT 1", UUID.class);
        jdbc.update("UPDATE unidad_medida SET b_estado_activo = false WHERE k_id_unidad_medida = ?", unidad);

        assertThat(metrologia.findAllActiveUnits()).extracting(MeasurementUnit::id).doesNotContain(unidad)
                .isNotEmpty();
        assertThat(metrologia.findAllActiveUnits()).allMatch(MeasurementUnit::estadoActivo);
    }
}
