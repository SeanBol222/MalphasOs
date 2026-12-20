package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CertificateReadingResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.ReferenceStandardResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.security.CertificateVisibility;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

/**
 * Lo que el servidor dice de un certificado en sus respuestas, y a quién (QA, segunda ronda completa, 2026-12-20):
 * quién subió el PDF vigente, la fecha leída dudosa y la visibilidad sin sesión. Datos inventados.
 */
class CertificateResponsesQaTest {

    private static final Instant AHORA = Instant.parse("2026-12-19T15:00:00Z");
    private static final String HUELLA = "c".repeat(64);

    private static final AnonymousAuthenticationToken ANONIMO = new AnonymousAuthenticationToken("clave", "anonimo",
            AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

    @Test
    @DisplayName("sin sesión, o anónimo, solo ve los PDF si la seguridad está apagada")
    void sinSesion() {
        assertThat(new CertificateVisibility(true).puedeVer(null)).isFalse();
        assertThat(new CertificateVisibility(true).puedeVer(ANONIMO)).isFalse();
        assertThat(new CertificateVisibility(false).puedeVer(null)).isTrue();
        assertThat(new CertificateVisibility(false).puedeVer(ANONIMO)).isTrue();
    }

    @Test
    @DisplayName("el PDF vigente dice quién lo subió")
    void quienLoSubio() {
        ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termómetro", null, "TE-1", "C-1",
                LocalDate.of(2027, 1, 31), new ReferenceStandardSheet(null, null, null, null, null, null), true,
                List.of(), HUELLA);
        CertificateFile pdf = new CertificateFile(HUELLA, "c.pdf", 2, 100, AHORA, UUID.randomUUID());

        ReferenceStandardResponse respuesta =
                ReferenceStandardResponse.from(patron, new StandardCertificates(pdf, "Ana Pérez", List.of()));

        assertThat(respuesta.certificadoPdf().subidoPor()).isEqualTo("Ana Pérez");
        assertThat(respuesta.certificadoPdf().huella()).isEqualTo(HUELLA);
    }

    @Test
    @DisplayName("la fecha leída viaja con su marca de dudosa")
    void fechaDudosa() {
        CertificateReading lectura = CertificateReading.reading(UUID.randomUUID(), HUELLA, "modelo", AHORA, null);
        lectura.propose(new CertificateProposal(new CertificateProposal.Serial("TE-1", 1, true),
                new CertificateProposal.Read<>("C-1", 1, false), new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(LocalDate.of(2026, 11, 12), 1, true),
                new CertificateProposal.Read<>(null, null, false), new CertificateProposal.Read<>(null, null, false),
                List.of()), 1, 1);

        CertificateReadingResponse respuesta = CertificateReadingResponse.from(new UploadedCertificate(lectura,
                new CertificateFile(HUELLA, "c.pdf", 1, 10, AHORA, null)));

        assertThat(respuesta.propuesta().fechaCalibracion().dudoso()).isTrue();
        assertThat(respuesta.propuesta().fechaCalibracion().valor()).isEqualTo(LocalDate.of(2026, 11, 12));
    }
}
