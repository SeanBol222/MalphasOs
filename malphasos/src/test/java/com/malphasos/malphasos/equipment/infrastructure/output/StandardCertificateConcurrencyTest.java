package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.SaveReferenceStandardCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import java.time.LocalDate;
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
 * Dos cambios del certificado de un mismo patrón a la vez, con dos hilos de verdad contra PostgreSQL (V77): con la
 * fila del patrón bloqueada, A→B y A→C dejan dos anteriores distintos, A y el que ganó primero; sin el candado los dos
 * archivarían A y uno de los dos certificados se perdería. Borra lo que inserta.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StandardCertificateConcurrencyTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);

    @Autowired private StandardCertificateServicePort certificados;
    @Autowired private ReferenceStandardServicePort patrones;
    @Autowired private ReferenceStandardPersistenceAdapter almacen;
    @Autowired private JdbcTemplate jdbc;

    private final List<UUID> patronesCreados = new ArrayList<>();
    private final List<String> huellas = new ArrayList<>();

    @AfterEach
    void borrarLoInsertado() {
        for (UUID patron : patronesCreados) {
            jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
            jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
            jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        }
        for (String huella : huellas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
    }

    private ReferenceStandard patron() {
        ReferenceStandard patron = ReferenceStandard.create("Termómetro", null, "S-" + System.nanoTime(), "CAL-A",
                VENCE, ReferenceStandardSheet.VACIA);
        almacen.save(patron);
        patronesCreados.add(patron.getId());
        return patron;
    }

    private UUID subida(UUID patron) {
        byte[] pdf = PdfDePrueba.conPaginas(1, "a-la-vez-" + UUID.randomUUID());
        huellas.add(CertificateFile.huellaDe(pdf));
        return certificados.upload(new UploadCertificateCommand(patron, pdf, "c.pdf", false, null)).lectura().getId();
    }

    private static List<String> aLaVez(Callable<String> uno, Callable<String> otro) throws Exception {
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            Future<String> a = hilos.submit(() -> {
                salida.await();
                return uno.call();
            });
            Future<String> b = hilos.submit(() -> {
                salida.await();
                return otro.call();
            });
            salida.countDown();
            return List.of(a.get(), b.get());
        } finally {
            hilos.shutdownNow();
        }
    }

    private List<String> anteriores(UUID patron) {
        return jdbc.queryForList("SELECT n_certificado FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?",
                String.class, patron);
    }

    @Test
    @DisplayName("dos confirmaciones de lecturas distintas a la vez: A→B y A→C dejan dos anteriores distintos")
    void dosConfirmaciones() throws Exception {
        ReferenceStandard patron = patron();
        UUID lecturaB = subida(patron.getId());
        UUID lecturaC = subida(patron.getId());

        aLaVez(() -> certificados.confirm(new ConfirmCertificateCommand(patron.getId(), lecturaB, "CAL-B", null,
                        null, VENCE, null, null, List.of(), false, null)).getCertificado(),
                () -> certificados.confirm(new ConfirmCertificateCommand(patron.getId(), lecturaC, "CAL-C", null,
                        null, VENCE, null, null, List.of(), false, null)).getCertificado());

        String vigente = almacen.findById(patron.getId()).orElseThrow().getCertificado();
        assertThat(anteriores(patron.getId())).hasSize(2).doesNotHaveDuplicates().contains("CAL-A")
                .doesNotContain(vigente);
    }

    @Test
    @DisplayName("dos renovaciones a mano a la vez: A→B y A→C dejan dos anteriores distintos")
    void dosRenovacionesAMano() throws Exception {
        ReferenceStandard patron = patron();

        aLaVez(() -> patrones.update(new SaveReferenceStandardCommand(patron.getId(), "Termómetro", null,
                        patron.getSerie(), "CAL-B", VENCE, ReferenceStandardSheet.VACIA)).getCertificado(),
                () -> patrones.update(new SaveReferenceStandardCommand(patron.getId(), "Termómetro", null,
                        patron.getSerie(), "CAL-C", VENCE, ReferenceStandardSheet.VACIA)).getCertificado());

        String vigente = almacen.findById(patron.getId()).orElseThrow().getCertificado();
        assertThat(anteriores(patron.getId())).hasSize(2).doesNotHaveDuplicates().contains("CAL-A")
                .doesNotContain(vigente);
    }
}
