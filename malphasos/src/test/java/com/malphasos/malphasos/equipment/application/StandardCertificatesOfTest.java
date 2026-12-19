package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.StandardCertificateService;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Los PDF y los anteriores de una lista de patrones (V77): una consulta por lote, no una por patrón. */
@ExtendWith(MockitoExtension.class)
class StandardCertificatesOfTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);
    private static final Instant AHORA = Instant.parse("2026-12-19T15:00:00Z");

    @Mock private CertificateFilePort archivos;
    @Mock private PreviousCertificatePort anteriores;
    @Mock private PersonCommunicationPort personas;

    @InjectMocks private StandardCertificateService servicio;

    private static ReferenceStandard patron(String huella) {
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Patrón", null, "S-" + UUID.randomUUID(), "C", VENCE,
                ReferenceStandardSheet.VACIA, true, List.of(), huella);
    }

    @Test
    @DisplayName("tres patrones, tres consultas: anteriores, archivos y nombres, cada una una vez")
    void unaConsultaPorLote() {
        String h1 = "1".repeat(64);
        String h2 = "2".repeat(64);
        String hViejo = "3".repeat(64);
        UUID ana = UUID.randomUUID();
        ReferenceStandard conPdf = patron(h1);
        ReferenceStandard deSuperUsuario = patron(h2);
        ReferenceStandard sinNada = patron(null);
        PreviousCertificate viejo = new PreviousCertificate(UUID.randomUUID(), conPdf.getId(), "C-0", null, null,
                VENCE, hViejo, AHORA);

        when(anteriores.findByStandards(any())).thenReturn(Map.of(conPdf.getId(), List.of(viejo)));
        when(archivos.findByHuellas(Set.of(h1, h2, hViejo))).thenReturn(Map.of(
                h1, new CertificateFile(h1, "a.pdf", 1, 10, AHORA, ana),
                h2, new CertificateFile(h2, "b.pdf", 1, 10, AHORA, null),
                hViejo, new CertificateFile(hViejo, "viejo.pdf", 1, 10, AHORA, null)));
        when(personas.namesOf(Set.of(ana))).thenReturn(Map.of(ana, "Ana Prueba"));

        Map<UUID, StandardCertificates> certificados = servicio.certificatesOf(List.of(conPdf, deSuperUsuario, sinNada));

        assertThat(certificados.get(conPdf.getId()).pdfVigente().nombre()).isEqualTo("a.pdf");
        assertThat(certificados.get(conPdf.getId()).subidoPor()).isEqualTo("Ana Prueba");
        assertThat(certificados.get(conPdf.getId()).anteriores()).singleElement()
                .satisfies(previo -> assertThat(previo.pdf().nombre()).isEqualTo("viejo.pdf"));
        assertThat(certificados.get(deSuperUsuario.getId()).subidoPor()).isNull();
        assertThat(certificados).doesNotContainKey(sinNada.getId());
        verify(anteriores, times(1)).findByStandards(any());
        verify(archivos, times(1)).findByHuellas(any());
        verify(personas, times(1)).namesOf(any());
    }

    @Test
    @DisplayName("sin PDF ni anteriores no se pregunta por archivos ni por nombres")
    void sinNadaQueBuscar() {
        when(anteriores.findByStandards(any())).thenReturn(Map.of());

        assertThat(servicio.certificatesOf(List.of(patron(null)))).isEmpty();
        verify(archivos, never()).findByHuellas(any());
        verify(personas, never()).namesOf(any());
    }
}
