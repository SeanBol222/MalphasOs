package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificateReadingPolicy;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardUsagePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.StandardCertificateService;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingLimitException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Bordes del servicio de los certificados (V77) que la segunda ronda completa encontró sin prueba (QA, 2026-12-20):
 * cada caso mata una mutación que la batería dejaba pasar. Sin red ni base; los PDF son bytes inventados.
 */
class StandardCertificateServiceQaTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);
    private static final Instant AHORA = Instant.parse("2026-12-19T15:00:00Z");
    private static final byte[] PDF = "%PDF-1.7 inventado".getBytes(StandardCharsets.US_ASCII);

    private final CertificateFilePort archivos = mock(CertificateFilePort.class);
    private final PreviousCertificatePort anteriores = mock(PreviousCertificatePort.class);
    private final PersonCommunicationPort personas = mock(PersonCommunicationPort.class);
    private final ReferenceStandardPersistencePort patrones = mock(ReferenceStandardPersistencePort.class);
    private final MetrologyCatalogPersistencePort metrologia = mock(MetrologyCatalogPersistencePort.class);
    private final CertificateReadingPort lecturas = mock(CertificateReadingPort.class);
    private final CertificatePdfPort pdf = mock(CertificatePdfPort.class);
    private final CertificateReaderPort lector = mock(CertificateReaderPort.class);
    private final EventDispatcherPort eventos = mock(EventDispatcherPort.class);
    private final ReferenceStandardUsagePort uso = mock(ReferenceStandardUsagePort.class);
    private final UUID celsius = UUID.randomUUID();

    private StandardCertificateService servicio;
    private ReferenceStandard patron;

    @BeforeEach
    void preparar() {
        servicio = new StandardCertificateService(archivos, anteriores, personas, patrones, metrologia, lecturas, pdf,
                lector, eventos, TransactionOperations.withoutTransaction(),
                Clock.fixed(AHORA, ZoneId.of("America/Bogota")), new CertificateReadingPolicy(2), uso);
        patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termohigrómetro", null, "TH-0000", "CAL-1", VENCE,
                new ReferenceStandardSheet(null, null, null, null, LocalDate.of(2026, 3, 1), "Laboratorio de ejemplo"),
                true, List.of(), "a".repeat(64));
        lenient().when(patrones.findById(patron.getId())).thenReturn(Optional.of(patron));
        lenient().when(patrones.findByIdForUpdate(patron.getId())).thenReturn(Optional.of(patron));
        lenient().when(patrones.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(pdf.countPages(any())).thenReturn(3);
        lenient().when(pdf.withoutRestrictions(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(archivos.findByHuella(any())).thenReturn(Optional.empty());
        lenient().when(lector.available()).thenReturn(true);
        lenient().when(lector.model()).thenReturn("modelo-de-prueba");
        lenient().when(lecturas.lockAndCountReadSince(any())).thenReturn(0L);
        lenient().when(uso.unitsInUse(any())).thenReturn(Set.of());
        lenient().when(metrologia.findAllActiveUnits())
                .thenReturn(List.of(new MeasurementUnit(celsius, UUID.randomUUID(), "°C", "grado Celsius", true)));
    }

    private UploadCertificateCommand subir(byte[] contenido, boolean leer) {
        return new UploadCertificateCommand(patron.getId(), contenido, "certificado.pdf", leer, null);
    }

    private static CertificateExtraction leido(Field serie, Field certificado, Field fecha) {
        return new CertificateExtraction(true, serie, certificado, Field.VACIO, fecha, Field.VACIO, Field.VACIO,
                List.of(new CertificateExtraction.Point("°C", "°C", "40 °C", "0.3", "2", false, 1, Confidence.ALTA)),
                100, 50);
    }

    private CertificateProposal proponer(CertificateExtraction leido) {
        when(lector.read(any(), any())).thenReturn(leido);
        return servicio.upload(subir(PDF, true)).lectura().getPropuesta();
    }

    @Test
    @DisplayName("con el tope lleno y la más antigua saliendo justo ahora de la hora, Retry-After es 1, nunca 0")
    void retryAfterAlMenosUno() {
        when(lecturas.lockAndCountReadSince(any())).thenReturn(2L);
        when(lecturas.oldestReadSince(any())).thenReturn(Optional.of(AHORA.minusSeconds(3600)));

        assertThatThrownBy(() -> servicio.upload(subir(PDF, true)))
                .isInstanceOfSatisfying(CertificateReadingLimitException.class,
                        e -> assertThat(e.segundosParaReintentar()).isEqualTo(1));
    }

    @Test
    @DisplayName("la propuesta compara la serie leída con la del patrón")
    void seriaDelPatron() {
        CertificateProposal propuesta = proponer(leido(new Field("th 0000", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO));

        assertThat(propuesta.serie().coincide()).isTrue();
    }

    @Test
    @DisplayName("la propuesta cree las páginas que el PDF tiene")
    void paginasDelPdf() {
        CertificateProposal propuesta = proponer(leido(Field.VACIO, new Field("LE-1", 3, Confidence.ALTA),
                Field.VACIO));

        assertThat(propuesta.certificado().pagina()).isEqualTo(3);
    }

    @Test
    @DisplayName("una calibración de mañana, en el reloj de la aplicación, no se cree; la de hoy sí")
    void hoyConElReloj() {
        CertificateProposal manana = proponer(leido(Field.VACIO, new Field("LE-1", 1, Confidence.ALTA),
                new Field("2026-12-20", 1, Confidence.ALTA)));
        CertificateProposal hoy = proponer(leido(Field.VACIO, new Field("LE-1", 1, Confidence.ALTA),
                new Field("2026-12-19", 1, Confidence.ALTA)));

        assertThat(manana.fechaCalibracion().valor()).isNull();
        assertThat(manana.fechaCalibracion().dudoso()).isTrue();
        assertThat(hoy.fechaCalibracion().valor()).isEqualTo(LocalDate.of(2026, 12, 19));
    }

    @Test
    @DisplayName("una lectura confirmada con la serie sin confirmar responde 037, no 038: lo confirmado va primero")
    void yaConfirmadaAntesQueLaSerie() {
        CertificateReading leida = CertificateReading.reading(patron.getId(), "b".repeat(64), "modelo", AHORA, null);
        leida.propose(new CertificateProposal(new CertificateProposal.Serial("OTRA-SERIE", 1, false),
                new CertificateProposal.Read<>("LE-1", 1, false), new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(null, null, false), new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(null, null, false), List.of()), 10, 10);
        leida.confirm(new ConfirmedCertificate(leida.getId(), "LE-1", null, null, VENCE, null, null, List.of(), true),
                null, AHORA);
        when(lecturas.findByIdForUpdate(leida.getId())).thenReturn(Optional.of(leida));

        assertThatThrownBy(() -> servicio.confirm(new ConfirmCertificateCommand(patron.getId(), leida.getId(),
                "CAL-2", null, null, VENCE, null, null, List.of(), false, null)))
                .isInstanceOf(CertificateReadingAlreadyConfirmedException.class);
        verify(patrones, never()).save(any());
    }

    @Test
    @DisplayName("la lectura guarda quién la confirmó, si tiene ficha")
    void quienConfirmo() {
        UUID sesion = UUID.randomUUID();
        when(personas.exists(sesion)).thenReturn(true);
        CertificateReading lectura = CertificateReading.uploaded(patron.getId(), "b".repeat(64), AHORA, null);
        when(lecturas.findByIdForUpdate(lectura.getId())).thenReturn(Optional.of(lectura));

        servicio.confirm(new ConfirmCertificateCommand(patron.getId(), lectura.getId(), "CAL-1", null, null, VENCE,
                null, null, List.of(), false, sesion));

        assertThat(lectura.getIdOperadorConfirmo()).isEqualTo(sesion);
        assertThat(lectura.getFechaConfirmado()).isEqualTo(AHORA);
    }

    @Test
    @DisplayName("sin patrones no se consulta nada")
    void loteVacio() {
        assertThat(servicio.certificatesOf(List.of())).isEmpty();
        verifyNoInteractions(anteriores, archivos, personas);
    }

    @Test
    @DisplayName("un archivo vacío se rechaza diciendo que está vacío")
    void vacio() {
        assertThatThrownBy(() -> servicio.upload(subir(new byte[0], false)))
                .isInstanceOf(CertificatePdfInvalidException.class).hasMessageContaining("vacío");
    }

    @Test
    @DisplayName("si el PDF no tiene páginas no se guarda nada")
    void sinPaginas() {
        when(pdf.countPages(any())).thenReturn(0);

        assertThatThrownBy(() -> servicio.upload(subir(PDF, false))).isInstanceOf(CertificatePdfInvalidException.class);
        verify(archivos, never()).saveIfAbsent(any(), any());
    }

    @Test
    @DisplayName("un archivo más corto que la cabecera de un PDF se rechaza como inválido, sin fallar")
    void cabeceraCorta() {
        assertThatThrownBy(() -> servicio.upload(subir("%PD".getBytes(StandardCharsets.US_ASCII), false)))
                .isInstanceOf(CertificatePdfInvalidException.class);
        verify(pdf, never()).countPages(any());
    }

    @Test
    @DisplayName("la cabecera se compara entera: «%PDX-» no es un PDF")
    void cabeceraEntera() {
        assertThatThrownBy(() -> servicio.upload(subir("%PDX-1.7 inventado".getBytes(StandardCharsets.US_ASCII), false)))
                .isInstanceOf(CertificatePdfInvalidException.class);
        verify(pdf, never()).countPages(any());
    }
}
