package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReplacedCertificate;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.CertificateFilePersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.PreviousCertificatePersistenceAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Los PDF de los certificados y los certificados anteriores contra PostgreSQL real (V77). Borra lo que inserta, por
 * identificador y en orden inverso, porque la base es compartida.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StandardCertificatePersistenceTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);

    @Autowired private ReferenceStandardPersistenceAdapter patrones;
    @Autowired private CertificateFilePersistenceAdapter archivos;
    @Autowired private PreviousCertificatePersistenceAdapter anteriores;
    @Autowired private JdbcTemplate jdbc;

    private final List<UUID> patronesCreados = new ArrayList<>();
    private final List<String> huellasCreadas = new ArrayList<>();

    @AfterEach
    void borrarLoInsertado() {
        for (UUID patron : patronesCreados) {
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

    private CertificateFile archivo(byte[] contenido, String nombre) {
        String huella = CertificateFile.huellaDe(contenido);
        CertificateFile archivo = new CertificateFile(huella, nombre, 2, contenido.length,
                Instant.now().truncatedTo(ChronoUnit.MICROS), null);
        archivos.saveIfAbsent(archivo, contenido);
        huellasCreadas.add(huella);
        return archivo;
    }

    private static byte[] bytes() {
        return ("%PDF-1.7 inventado " + UUID.randomUUID()).getBytes();
    }

    @Test
    @DisplayName("un archivo va y vuelve, sus bytes aparte")
    void idaYVueltaDelArchivo() {
        byte[] contenido = bytes();
        CertificateFile archivo = archivo(contenido, "certificado.pdf");

        assertThat(archivos.findByHuella(archivo.huella())).contains(archivo);
        assertThat(archivos.contentOf(archivo.huella())).hasValueSatisfying(b -> assertThat(b).isEqualTo(contenido));
        assertThat(archivos.findByHuellas(List.of(archivo.huella(), "f".repeat(64))))
                .containsOnlyKeys(archivo.huella());
    }

    @Test
    @DisplayName("el mismo PDF subido dos veces se guarda una vez, con el nombre de la primera")
    void laMismaHuellaUnaVez() {
        byte[] contenido = bytes();
        archivo(contenido, "primero.pdf");
        archivo(contenido, "segundo.pdf");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(contenido))).isEqualTo(1);
        assertThat(archivos.findByHuella(CertificateFile.huellaDe(contenido)).orElseThrow().nombre())
                .isEqualTo("primero.pdf");
    }

    @Test
    @DisplayName("la huella del PDF vigente va y vuelve con el patrón")
    void laHuellaDelPatron() {
        ReferenceStandard patron = patron();
        CertificateFile archivo = archivo(bytes(), "certificado.pdf");
        patron.attachCertificate("CAL-1", null, null, VENCE, null, null, archivo.huella());
        patrones.save(patron);

        assertThat(patrones.findById(patron.getId()).orElseThrow().getHuellaCertificado()).isEqualTo(archivo.huella());
        assertThat(patrones.findAll()).filteredOn(p -> p.getId().equals(patron.getId()))
                .extracting(ReferenceStandard::getHuellaCertificado).containsExactly(archivo.huella());
    }

    @Test
    @DisplayName("los anteriores vuelven por patrón, el más reciente primero, con y sin PDF")
    void losAnteriores() {
        ReferenceStandard uno = patron();
        ReferenceStandard otro = patron();
        CertificateFile archivo = archivo(bytes(), "viejo.pdf");
        Instant antes = Instant.parse("2026-01-01T10:00:00Z");
        Instant despues = Instant.parse("2026-06-01T10:00:00Z");

        anteriores.save(PreviousCertificate.of(uno.getId(),
                new ReplacedCertificate("CAL-0", "Laboratorio", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1),
                        archivo.huella()), antes));
        anteriores.save(PreviousCertificate.of(uno.getId(),
                new ReplacedCertificate("CAL-00", null, null, LocalDate.of(2026, 6, 1), null), despues));
        anteriores.save(PreviousCertificate.of(otro.getId(),
                new ReplacedCertificate("X-1", null, null, LocalDate.of(2026, 6, 1), null), antes));

        Map<UUID, List<PreviousCertificate>> porPatron = anteriores.findByStandards(List.of(uno.getId(), otro.getId()));

        assertThat(porPatron.get(uno.getId())).extracting(PreviousCertificate::certificado)
                .containsExactly("CAL-00", "CAL-0");
        assertThat(porPatron.get(uno.getId()).get(1).huellaCertificado()).isEqualTo(archivo.huella());
        assertThat(porPatron.get(uno.getId()).get(1).fechaCalibracion()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(porPatron.get(uno.getId()).get(1).reemplazado()).isEqualTo(antes);
        assertThat(porPatron.get(otro.getId())).extracting(PreviousCertificate::certificado).containsExactly("X-1");
        assertThat(anteriores.existsWithFile(uno.getId(), archivo.huella())).isTrue();
        assertThat(anteriores.existsWithFile(otro.getId(), archivo.huella())).isFalse();
    }
}
