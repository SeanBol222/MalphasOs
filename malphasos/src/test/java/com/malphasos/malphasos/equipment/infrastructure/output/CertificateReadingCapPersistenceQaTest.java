package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.CertificateReadingPersistenceAdapter;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El tope de lecturas por hora contra PostgreSQL real (QA, segunda ronda completa, 2026-12-20): la más antigua de la
 * ventana decide el Retry-After, y el candado hace que una segunda reserva a la vez espere y cuente la primera.
 * Borra lo que inserta.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CertificateReadingCapPersistenceQaTest {

    @Autowired private CertificateReadingPersistenceAdapter lecturas;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transacciones;

    private UUID patron;
    private final String huella = "9".repeat(63) + "d";

    @BeforeEach
    void unPatronYUnArchivo() {
        jdbc.update("DELETE FROM lectura_certificado WHERE n_modelo = 'modelo-qa-tope'");
        patron = UUID.randomUUID();
        jdbc.update("INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                + " f_vencimiento_certificado, b_estado_activo) VALUES (?, 'Termómetro', ?, 'C-1', ?, true)",
                patron, "TOPE-" + System.nanoTime(), LocalDate.of(2027, 1, 31));
        jdbc.update("INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas,"
                + " i_tamano_bytes, f_subido) VALUES (?, ?, 'c.pdf', 1, 3, ?) ON CONFLICT DO NOTHING", huella,
                new byte[] {1, 2, 3}, Timestamp.from(Instant.now()));
    }

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
    }

    private void unaLectura(Instant cuando) {
        jdbc.update("INSERT INTO lectura_certificado (k_id_lectura, k_id_equipo_patron, k_huella_certificado,"
                + " n_estado, n_modelo, f_lectura) VALUES (?, ?, ?, 'SUBIDA', 'modelo-qa-tope', ?)",
                UUID.randomUUID(), patron, huella, Timestamp.from(cuando));
    }

    @Test
    @DisplayName("la más antigua de la ventana es la que sale primero de ella, no la más reciente")
    void laMasAntigua() {
        Instant ahora = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        unaLectura(ahora.minus(50, ChronoUnit.MINUTES));
        unaLectura(ahora.minus(10, ChronoUnit.MINUTES));

        assertThat(lecturas.oldestReadSince(ahora.minus(1, ChronoUnit.HOURS)))
                .hasValue(ahora.minus(50, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("dos reservas a la vez: la segunda espera el candado y cuenta la de la primera")
    void elCandadoSerializa() throws Exception {
        TransactionTemplate enTransaccion = new TransactionTemplate(transacciones);
        Instant desde = Instant.now().minus(1, ChronoUnit.HOURS);
        CountDownLatch primeraContó = new CountDownLatch(1);

        CompletableFuture<Long> primera = CompletableFuture.supplyAsync(() -> enTransaccion.execute(estado -> {
            long cuantas = lecturas.lockAndCountReadSince(desde);
            primeraContó.countDown();
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            unaLectura(Instant.now());
            return cuantas;
        }));
        assertThat(primeraContó.await(20, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Long> segunda = CompletableFuture.supplyAsync(
                () -> enTransaccion.execute(estado -> lecturas.lockAndCountReadSince(desde)));

        long antes = jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE n_modelo IS NOT NULL"
                + " AND f_lectura >= ?", Long.class, Timestamp.from(desde));
        assertThat(primera.get(30, TimeUnit.SECONDS)).isEqualTo(antes);
        assertThat(segunda.get(30, TimeUnit.SECONDS)).isEqualTo(antes + 1);
    }
}
