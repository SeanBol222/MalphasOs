package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReplacedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesClearedEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUpdatedEvent;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** El certificado en PDF de un equipo patrón (V77, 2026-12-19): qué sale al renovar y qué se conserva. */
class ReferenceStandardCertificateTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);
    private static final String PDF = "a".repeat(64);
    private static final String OTRO_PDF = "b".repeat(64);

    private final UUID celsius = UUID.randomUUID();

    private ReferenceStandard conPdf(boolean activo) {
        ReferenceStandardSheet ficha = new ReferenceStandardSheet("TH-1", "PT-01", "10 a 50 °C", "0,1 °C",
                LocalDate.of(2026, 3, 1), "Laboratorio de ejemplo");
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Termohigrómetro", "Marca", "SN-1", "CAL-1", VENCE,
                ficha, activo, List.of(new StandardUncertainty(celsius, new BigDecimal("0.300000"),
                        new BigDecimal("2.00"))), PDF);
    }

    @Nested
    class AlCorregirConElFormulario {

        @Test
        @DisplayName("si cambia el número, sale el vigente con su PDF, y el patrón queda sin PDF")
        void cambiaElNumero() {
            ReferenceStandard patron = conPdf(true);

            Optional<ReplacedCertificate> saliente = patron.update("Termohigrómetro", "Marca", "SN-1", "CAL-2",
                    VENCE.plusYears(1), patron.getFicha());

            assertThat(saliente).contains(new ReplacedCertificate("CAL-1", "Laboratorio de ejemplo",
                    LocalDate.of(2026, 3, 1), VENCE, PDF));
            assertThat(patron.getHuellaCertificado()).isNull();
            assertThat(patron.getIncertidumbres()).isEmpty();
        }

        @Test
        @DisplayName("si no cambia el número, no sale ninguno y el PDF se conserva")
        void mismoNumero() {
            ReferenceStandard patron = conPdf(true);

            Optional<ReplacedCertificate> saliente = patron.update("Otro nombre", "Marca", "SN-1", "CAL-1",
                    VENCE.plusYears(1), patron.getFicha());

            assertThat(saliente).isEmpty();
            assertThat(patron.getHuellaCertificado()).isEqualTo(PDF);
        }

        @Test
        @DisplayName("sin PDF también sale, con la huella nula")
        void sinPdf() {
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "SN-1", "CAL-1",
                    VENCE, ReferenceStandardSheet.VACIA, true, List.of());

            assertThat(patron.update("Pesas", null, "SN-1", "CAL-2", VENCE, ReferenceStandardSheet.VACIA))
                    .contains(new ReplacedCertificate("CAL-1", null, null, VENCE, null));
        }

        @Test
        @DisplayName("sin ningún cambio no sale nada")
        void sinCambios() {
            ReferenceStandard patron = conPdf(true);

            assertThat(patron.update("Termohigrómetro", "Marca", "SN-1", "CAL-1", VENCE, patron.getFicha())).isEmpty();
            assertThat(patron.pullEvents()).isEmpty();
        }
    }

    @Nested
    class AlConfirmarUnCertificado {

        @Test
        @DisplayName("con el mismo número completa: cambia los datos y el PDF, no sale ninguno y las U se quedan")
        void completa() {
            ReferenceStandard patron = conPdf(true);

            Optional<ReplacedCertificate> saliente = patron.attachCertificate(" CAL-1 ", "Otro laboratorio",
                    LocalDate.of(2026, 4, 1), VENCE.plusMonths(1), "0 a 60 °C", "0,01 °C", OTRO_PDF);

            assertThat(saliente).isEmpty();
            assertThat(patron.getCertificado()).isEqualTo("CAL-1");
            assertThat(patron.getHuellaCertificado()).isEqualTo(OTRO_PDF);
            assertThat(patron.getVencimientoCertificado()).isEqualTo(VENCE.plusMonths(1));
            assertThat(patron.getFicha()).isEqualTo(new ReferenceStandardSheet("TH-1", "PT-01", "0 a 60 °C",
                    "0,01 °C", LocalDate.of(2026, 4, 1), "Otro laboratorio"));
            assertThat(patron.getIncertidumbres()).hasSize(1);
        }

        @Test
        @DisplayName("con otro número renueva: sale el vigente con su PDF y sus U se borran")
        void renueva() {
            ReferenceStandard patron = conPdf(true);

            Optional<ReplacedCertificate> saliente = patron.attachCertificate("CAL-2", null, null,
                    VENCE.plusYears(1), null, null, OTRO_PDF);

            assertThat(saliente).contains(new ReplacedCertificate("CAL-1", "Laboratorio de ejemplo",
                    LocalDate.of(2026, 3, 1), VENCE, PDF));
            assertThat(patron.getCertificado()).isEqualTo("CAL-2");
            assertThat(patron.getHuellaCertificado()).isEqualTo(OTRO_PDF);
            assertThat(patron.getIncertidumbres()).isEmpty();
            assertThat(patron.pullEvents()).hasAtLeastOneElementOfType(ReferenceStandardUpdatedEvent.class)
                    .hasAtLeastOneElementOfType(ReferenceStandardUncertaintiesClearedEvent.class);
        }

        @Test
        @DisplayName("el modelo y el código interno no son del certificado y no cambian")
        void laFichaQueNoEsDelCertificado() {
            ReferenceStandard patron = conPdf(true);

            patron.attachCertificate("CAL-2", null, null, VENCE, null, null, OTRO_PDF);

            assertThat(patron.getFicha().modelo()).isEqualTo("TH-1");
            assertThat(patron.getFicha().codigoInterno()).isEqualTo("PT-01");
        }

        @Test
        @DisplayName("lo mismo que ya tenía no emite nada")
        void loMismo() {
            ReferenceStandard patron = conPdf(true);

            assertThat(patron.attachCertificate("CAL-1", "Laboratorio de ejemplo", LocalDate.of(2026, 3, 1), VENCE,
                    "10 a 50 °C", "0,1 °C", PDF)).isEmpty();
            assertThat(patron.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("un patrón retirado no recibe certificados")
        void retirado() {
            ReferenceStandard patron = conPdf(false);

            assertThatThrownBy(() -> patron.attachCertificate("CAL-2", null, null, VENCE, null, null, OTRO_PDF))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("retirado");
        }

        @Test
        @DisplayName("la calibración no puede ser posterior al vencimiento")
        void calibracionPosterior() {
            ReferenceStandard patron = conPdf(true);

            assertThatThrownBy(() -> patron.attachCertificate("CAL-2", null, VENCE.plusDays(1), VENCE, null, null,
                    OTRO_PDF)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("sin número, sin vencimiento o con una huella mal formada no se pone")
        void datosObligatorios() {
            ReferenceStandard patron = conPdf(true);

            assertThatThrownBy(() -> patron.attachCertificate("  ", null, null, VENCE, null, null, OTRO_PDF))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> patron.attachCertificate("CAL-2", null, null, null, null, null, OTRO_PDF))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> patron.attachCertificate("CAL-2", null, null, VENCE, null, null, "ABC"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> patron.attachCertificate("C".repeat(81), null, null, VENCE, null, null,
                    OTRO_PDF)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class ElArchivo {

        @Test
        @DisplayName("la huella es el SHA-256 de los bytes, en minúsculas")
        void laHuella() {
            assertThat(CertificateFile.huellaDe("abc".getBytes(StandardCharsets.US_ASCII)))
                    .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        }

        @Test
        @DisplayName("el nombre pierde la ruta, los caracteres de control, las comillas y los puntos del comienzo")
        void elNombreSeSanea() {
            assertThat(CertificateFile.sanitizeName("C:\\Users\\ana\\cert.pdf")).isEqualTo("cert.pdf");
            assertThat(CertificateFile.sanitizeName("../../etc/passwd")).isEqualTo("passwd");
            assertThat(CertificateFile.sanitizeName("cert\r\nX-Malo: 1\".pdf")).isEqualTo("certX-Malo: 1.pdf");
            assertThat(CertificateFile.sanitizeName("..oculto.pdf")).isEqualTo("oculto.pdf");
            assertThat(CertificateFile.sanitizeName("cert\u202Efdp.exe")).isEqualTo("certfdp.exe");
        }

        @Test
        @DisplayName("un nombre vacío o que no deja nada lleva el de siempre")
        void sinNombre() {
            assertThat(CertificateFile.sanitizeName(null)).isEqualTo(CertificateFile.NOMBRE_POR_DEFECTO);
            assertThat(CertificateFile.sanitizeName("  ")).isEqualTo(CertificateFile.NOMBRE_POR_DEFECTO);
            assertThat(CertificateFile.sanitizeName("carpeta/")).isEqualTo(CertificateFile.NOMBRE_POR_DEFECTO);
        }

        @Test
        @DisplayName("un nombre largo se recorta a 200 caracteres sin partir un emoji")
        void nombreLargo() {
            String largo = "ñ".repeat(199) + "😀😀";

            String saneado = CertificateFile.sanitizeName(largo);

            assertThat(saneado.codePointCount(0, saneado.length())).isEqualTo(200);
            assertThat(saneado).endsWith("😀");
        }

        @Test
        @DisplayName("un archivo dice de 1 a 30 páginas y de 1 byte a 20 MB")
        void losLimites() {
            Instant ahora = Instant.now();
            new CertificateFile(PDF, "x.pdf", 30, CertificateFile.MAXIMO_BYTES, ahora, null);

            assertThatThrownBy(() -> new CertificateFile(PDF, "x.pdf", 31, 1, ahora, null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CertificateFile(PDF, "x.pdf", 1, CertificateFile.MAXIMO_BYTES + 1, ahora,
                    null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CertificateFile("x", "x.pdf", 1, 1, ahora, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
