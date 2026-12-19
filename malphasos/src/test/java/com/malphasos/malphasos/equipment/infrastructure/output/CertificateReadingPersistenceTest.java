package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.CertificateFilePersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.CertificateReadingPersistenceAdapter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Las lecturas de los certificados contra PostgreSQL real (V77): ida y vuelta con lo propuesto y lo confirmado como
 * JSON, y dos confirmaciones a la vez de la misma lectura (R7). Borra lo que inserta.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CertificateReadingPersistenceTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);

    @Autowired private ReferenceStandardPersistenceAdapter patrones;
    @Autowired private CertificateFilePersistenceAdapter archivos;
    @Autowired private CertificateReadingPersistenceAdapter lecturas;
    @Autowired private StandardCertificateServicePort servicio;
    @Autowired private JdbcTemplate jdbc;

    private final List<UUID> patronesCreados = new ArrayList<>();
    private final List<String> huellasCreadas = new ArrayList<>();

    @AfterEach
    void borrarLoInsertado() {
        for (UUID patron : patronesCreados) {
            jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
            jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
            jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        }
        for (String huella : huellasCreadas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
    }

    private ReferenceStandard patron() {
        ReferenceStandard patron = ReferenceStandard.create("Termómetro", null, "S-" + System.nanoTime(), "CAL-1",
                VENCE, ReferenceStandardSheet.VACIA);
        patrones.save(patron);
        patronesCreados.add(patron.getId());
        return patron;
    }

    private String archivo() {
        byte[] contenido = ("%PDF-1.7 inventado " + UUID.randomUUID()).getBytes();
        String huella = CertificateFile.huellaDe(contenido);
        archivos.saveIfAbsent(new CertificateFile(huella, "c.pdf", 1, contenido.length, Instant.now(), null),
                contenido);
        huellasCreadas.add(huella);
        return huella;
    }

    @Test
    @DisplayName("una lectura propuesta y confirmada va y vuelve, con su propuesta y lo confirmado")
    void idaYVuelta() {
        ReferenceStandard patron = patron();
        String huella = archivo();
        Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID unidad = UUID.randomUUID();
        CertificateProposal propuesta = new CertificateProposal(
                new CertificateProposal.Serial("S-1", 1, false),
                new CertificateProposal.Read<>("LE-0001", 1, false),
                new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(LocalDate.of(2026, 11, 12), 1, true),
                new CertificateProposal.Read<>("10 °C a 50 °C", 1, false),
                new CertificateProposal.Read<>("0,1 °C", 2, true),
                List.of(new CertificateProposal.Uncertainty(unidad, "°C", new BigDecimal("0.30"), new BigDecimal("2"),
                        2, "40 °C", 5, false, null)));

        CertificateReading lectura = CertificateReading.reading(patron.getId(), huella, "modelo-de-prueba", ahora,
                null);
        lecturas.save(lectura);
        lectura.propose(propuesta, 1200, 300);
        lecturas.save(lectura);
        ConfirmedCertificate confirmado = new ConfirmedCertificate(lectura.getId(), "LE-0001", null,
                LocalDate.of(2026, 11, 12), LocalDate.of(2027, 11, 12), null, null,
                List.of(new StandardUncertainty(unidad, new BigDecimal("0.3"), new BigDecimal("2"))), true);
        lectura.confirm(confirmado, null, ahora.plusSeconds(60));
        lecturas.save(lectura);

        CertificateReading leida = lecturas.findByIdForUpdate(lectura.getId()).orElseThrow();

        assertThat(leida.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
        assertThat(leida.getModelo()).isEqualTo("modelo-de-prueba");
        assertThat(leida.getTokensEntrada()).isEqualTo(1200);
        assertThat(leida.getTokensSalida()).isEqualTo(300);
        assertThat(leida.getFechaLectura()).isEqualTo(ahora);
        assertThat(leida.getFechaConfirmado()).isEqualTo(ahora.plusSeconds(60));
        assertThat(leida.getPropuesta()).isEqualTo(propuesta);
        assertThat(leida.getConfirmado()).isEqualTo(confirmado);
        assertThat(lecturas.existsForStandardWithFile(patron.getId(), huella)).isTrue();
        assertThat(lecturas.existsForStandardWithFile(UUID.randomUUID(), huella)).isFalse();
    }

    @Test
    @DisplayName("una lectura confirmada no se vuelve a escribir: un guardado tardío no deshace la confirmación")
    void laConfirmacionNoSeDeshace() {
        ReferenceStandard patron = patron();
        String huella = archivo();
        Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
        CertificateReading lectura = CertificateReading.reading(patron.getId(), huella, "modelo", ahora, null);
        lecturas.save(lectura);
        CertificateReading enMemoriaVieja = CertificateReading.rehydrate(lectura.getId(), patron.getId(), huella,
                CertificateReadingState.SUBIDA, null, "modelo", null, null, null, null, ahora, null, null, null);
        lectura.confirm(new ConfirmedCertificate(lectura.getId(), "C-2", null, null, VENCE, null, null, List.of(),
                false), null, ahora.plusSeconds(5));
        lecturas.save(lectura);

        enMemoriaVieja.fail(CertificateReadingFailure.SERVICIO_NO_RESPONDE, 10, 1);
        lecturas.save(enMemoriaVieja);

        CertificateReading leida = lecturas.findByIdForUpdate(lectura.getId()).orElseThrow();
        assertThat(leida.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
        assertThat(leida.getMotivo()).isNull();
        assertThat(leida.getConfirmado().certificado()).isEqualTo("C-2");
    }

    @Test
    @DisplayName("una lectura fallida guarda su motivo y sus tokens nulos")
    void fallida() {
        ReferenceStandard patron = patron();
        CertificateReading lectura = CertificateReading.reading(patron.getId(), archivo(), "modelo-de-prueba",
                Instant.now(), null);
        lectura.fail(CertificateReadingFailure.RESPUESTA_INVALIDA, null, null);
        lecturas.save(lectura);

        CertificateReading leida = lecturas.findByIdForUpdate(lectura.getId()).orElseThrow();
        assertThat(leida.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
        assertThat(leida.getMotivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
        assertThat(leida.getTokensEntrada()).isNull();
        assertThat(leida.getPropuesta()).isNull();
    }

    @Test
    @DisplayName("dos confirmaciones a la vez de la misma lectura: una gana y la otra encuentra que ya se confirmó (R7)")
    void dosALaVez() throws Exception {
        ReferenceStandard patron = patron();
        byte[] pdf = PdfDePrueba.conPaginas(1, "a-la-vez-" + UUID.randomUUID());
        huellasCreadas.add(CertificateFile.huellaDe(pdf));
        UUID lectura = servicio.upload(new UploadCertificateCommand(patron.getId(), pdf, "c.pdf", false, null))
                .lectura().getId();

        CountDownLatch salida = new CountDownLatch(1);
        Callable<String> confirmar = () -> {
            salida.await();
            try {
                servicio.confirm(new ConfirmCertificateCommand(patron.getId(), lectura, "CAL-" + UUID.randomUUID()
                        .toString().substring(0, 8), null, null, VENCE, null, null, List.of(), false, null));
                return "confirmo";
            } catch (CertificateReadingAlreadyConfirmedException yaConfirmada) {
                return "409";
            }
        };

        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            Future<String> uno = hilos.submit(confirmar);
            Future<String> otro = hilos.submit(confirmar);
            salida.countDown();

            assertThat(List.of(uno.get(), otro.get())).containsExactlyInAnyOrder("confirmo", "409");
        } finally {
            hilos.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?",
                Integer.class, patron.getId())).isEqualTo(1);
    }
}
