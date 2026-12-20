package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificateReadingPolicy;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderException;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.StandardCertificateService;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooLargeException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooManyPagesException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReaderUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingLimitException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateSerialMismatchException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardRetiredException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Subir y confirmar el certificado de un patrón (V77), sin red ni base: R1, R2, R7, R8, R9 y R10. La lectura con IA
 * tiene sus propias pruebas.
 */
class StandardCertificateServiceTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);
    private static final Instant AHORA = Instant.parse("2026-12-19T15:00:00Z");
    private static final byte[] PDF = "%PDF-1.7 inventado".getBytes(StandardCharsets.US_ASCII);
    private static final String HUELLA_VIEJA = "a".repeat(64);

    private final CertificateFilePort archivos = mock(CertificateFilePort.class);
    private final PreviousCertificatePort anteriores = mock(PreviousCertificatePort.class);
    private final PersonCommunicationPort personas = mock(PersonCommunicationPort.class);
    private final ReferenceStandardPersistencePort patrones = mock(ReferenceStandardPersistencePort.class);
    private final MetrologyCatalogPersistencePort metrologia = mock(MetrologyCatalogPersistencePort.class);
    private final CertificateReadingPort lecturas = mock(CertificateReadingPort.class);
    private final CertificatePdfPort pdf = mock(CertificatePdfPort.class);
    private final CertificateReaderPort lector = mock(CertificateReaderPort.class);
    private final EventDispatcherPort eventos = mock(EventDispatcherPort.class);
    private final com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardUsagePort uso =
            mock(com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardUsagePort.class);

    private StandardCertificateService servicio;
    private ReferenceStandard patron;
    private final UUID celsius = UUID.randomUUID();

    @BeforeEach
    void preparar() {
        servicio = new StandardCertificateService(archivos, anteriores, personas, patrones, metrologia, lecturas, pdf,
                lector, eventos, TransactionOperations.withoutTransaction(),
                Clock.fixed(AHORA, ZoneId.of("America/Bogota")), new CertificateReadingPolicy(2), uso);
        patron = patron(true);
        lenient().when(patrones.findById(patron.getId())).thenReturn(Optional.of(patron));
        lenient().when(patrones.findByIdForUpdate(patron.getId())).thenReturn(Optional.of(patron));
        lenient().when(patrones.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(pdf.countPages(any())).thenReturn(3);
        lenient().when(pdf.withoutRestrictions(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(archivos.findByHuella(any())).thenReturn(Optional.empty());
        lenient().when(metrologia.findUnitById(celsius))
                .thenReturn(Optional.of(new MeasurementUnit(celsius, UUID.randomUUID(), "°C", "grado Celsius", true)));
    }

    private static ReferenceStandard patron(boolean activo) {
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Termohigrómetro", null, "TH-0000", "CAL-1", VENCE,
                new ReferenceStandardSheet(null, null, null, null, LocalDate.of(2026, 3, 1), "Laboratorio de ejemplo"),
                activo, List.of(), HUELLA_VIEJA);
    }

    private UploadCertificateCommand subir(byte[] contenido, boolean leer) {
        return new UploadCertificateCommand(patron.getId(), contenido, "C:\\\\carpeta\\\\certificado.pdf", leer, null);
    }

    @Nested
    class Subir {

        @Test
        @DisplayName("sin pedir leer, el archivo y una lectura SUBIDA se guardan, con el nombre saneado (R1, R3)")
        void sinLeer() {
            UploadedCertificate subida = servicio.upload(subir(PDF, false));

            ArgumentCaptor<CertificateFile> archivo = ArgumentCaptor.forClass(CertificateFile.class);
            verify(archivos).saveIfAbsent(archivo.capture(), any());
            assertThat(archivo.getValue().huella()).isEqualTo(CertificateFile.huellaDe(PDF));
            assertThat(archivo.getValue().nombre()).isEqualTo("certificado.pdf");
            assertThat(archivo.getValue().paginas()).isEqualTo(3);
            assertThat(archivo.getValue().tamanoBytes()).isEqualTo(PDF.length);
            assertThat(archivo.getValue().subido()).isEqualTo(AHORA);
            assertThat(subida.lectura().getEstado()).isEqualTo(CertificateReadingState.SUBIDA);
            assertThat(subida.lectura().getModelo()).isNull();
            verify(lecturas).save(subida.lectura());
            verify(lector, never()).available();
        }

        @Test
        @DisplayName("pedir leer sin clave responde que el servidor no lee, y no guarda nada (R1)")
        void leerSinClave() {
            when(lector.available()).thenReturn(false);

            assertThatThrownBy(() -> servicio.upload(subir(PDF, true)))
                    .isInstanceOf(CertificateReaderUnavailableException.class);
            verify(archivos, never()).saveIfAbsent(any(), any());
            verify(lecturas, never()).save(any());
        }

        @Test
        @DisplayName("quien sube queda anotado si tiene ficha, y nulo si no (el SuperUsuario)")
        void elOperador() {
            UUID ana = UUID.randomUUID();
            UUID superUsuario = UUID.randomUUID();
            when(personas.exists(ana)).thenReturn(true);
            when(personas.exists(superUsuario)).thenReturn(false);

            UploadedCertificate deAna = servicio.upload(
                    new UploadCertificateCommand(patron.getId(), PDF, "c.pdf", false, ana));
            UploadedCertificate delSuper = servicio.upload(
                    new UploadCertificateCommand(patron.getId(), PDF, "c.pdf", false, superUsuario));

            assertThat(deAna.lectura().getIdOperador()).isEqualTo(ana);
            assertThat(delSuper.lectura().getIdOperador()).isNull();
        }

        @Test
        @DisplayName("un patrón que no existe responde que no existe")
        void patronInexistente() {
            when(patrones.findById(any())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> servicio.upload(
                    new UploadCertificateCommand(UUID.randomUUID(), PDF, "c.pdf", false, null)))
                    .isInstanceOf(ReferenceStandardNotFoundException.class);
        }

        @Test
        @DisplayName("un patrón retirado no recibe archivos (R10)")
        void retirado() {
            ReferenceStandard retirado = patron(false);
            when(patrones.findById(retirado.getId())).thenReturn(Optional.of(retirado));

            assertThatThrownBy(() -> servicio.upload(
                    new UploadCertificateCommand(retirado.getId(), PDF, "c.pdf", false, null)))
                    .isInstanceOf(ReferenceStandardRetiredException.class);
            verify(archivos, never()).saveIfAbsent(any(), any());
        }

        @Test
        @DisplayName("un archivo vacío no es un PDF (R2)")
        void vacio() {
            assertThatThrownBy(() -> servicio.upload(subir(new byte[0], false)))
                    .isInstanceOf(CertificatePdfInvalidException.class);
        }

        @Test
        @DisplayName("lo que no empieza por %PDF- no es un PDF, diga lo que diga el navegador, y no se abre (R2)")
        void noEmpiezaComoPdf() {
            assertThatThrownBy(() -> servicio.upload(subir("<html>%PDF-".getBytes(StandardCharsets.US_ASCII), false)))
                    .isInstanceOf(CertificatePdfInvalidException.class);
            verify(pdf, never()).countPages(any());
        }

        @Test
        @DisplayName("más de 20 MB no se abre: 413 (R2)")
        void demasiadoGrande() {
            byte[] grande = new byte[CertificateFile.MAXIMO_BYTES + 1];
            System.arraycopy(PDF, 0, grande, 0, PDF.length);

            assertThatThrownBy(() -> servicio.upload(subir(grande, false)))
                    .isInstanceOf(CertificatePdfTooLargeException.class);
            verify(pdf, never()).countPages(any());
        }

        @Test
        @DisplayName("20 MB justos sí entran (R2)")
        void veinteMegasJustos() {
            byte[] justo = new byte[CertificateFile.MAXIMO_BYTES];
            System.arraycopy(PDF, 0, justo, 0, PDF.length);

            assertThat(servicio.upload(subir(justo, false)).lectura().getEstado())
                    .isEqualTo(CertificateReadingState.SUBIDA);
        }

        @Test
        @DisplayName("más de 30 páginas no entra; 30 sí (R2)")
        void paginas() {
            when(pdf.countPages(any())).thenReturn(31);
            assertThatThrownBy(() -> servicio.upload(subir(PDF, false)))
                    .isInstanceOf(CertificatePdfTooManyPagesException.class);

            when(pdf.countPages(any())).thenReturn(30);
            assertThat(servicio.upload(subir(PDF, false)).archivo().paginas()).isEqualTo(30);
        }

        @Test
        @DisplayName("un PDF cifrado o roto no se guarda (R2)")
        void cifrado() {
            when(pdf.countPages(any())).thenThrow(new CertificatePdfInvalidException("esta cifrado"));

            assertThatThrownBy(() -> servicio.upload(subir(PDF, false)))
                    .isInstanceOf(CertificatePdfInvalidException.class);
            verify(archivos, never()).saveIfAbsent(any(), any());
        }

        @Test
        @DisplayName("si el PDF no se pudo revisar ahora, la subida se rechaza con cuándo volver, sin guardar ni leer")
        void revisionNoDisponible() {
            when(lector.available()).thenReturn(true);
            when(pdf.countPages(any())).thenThrow(new CertificateInspectionUnavailableException(20));

            for (boolean leer : new boolean[] {false, true}) {
                assertThatThrownBy(() -> servicio.upload(subir(PDF, leer)))
                        .isInstanceOfSatisfying(CertificateInspectionUnavailableException.class,
                                ahoraNo -> assertThat(ahoraNo.segundosParaReintentar()).isEqualTo(20));
            }
            verify(archivos, never()).saveIfAbsent(any(), any());
            verify(lector, never()).read(any(), any());
        }

        @Test
        @DisplayName("la respuesta dice el archivo como quedó guardado: el de la primera subida (R4)")
        void elArchivoGuardado() {
            CertificateFile primero = new CertificateFile(CertificateFile.huellaDe(PDF), "primero.pdf", 3, PDF.length,
                    AHORA.minusSeconds(60), null);
            when(archivos.findByHuella(CertificateFile.huellaDe(PDF))).thenReturn(Optional.of(primero));

            assertThat(servicio.upload(subir(PDF, false)).archivo()).isEqualTo(primero);
        }
    }

    @Nested
    class LeerConIa {

        private final CertificateExtraction leido = new CertificateExtraction(true,
                new Field("OTRA-1", 1, Confidence.ALTA), new Field("LE-2026-0412", 1, Confidence.ALTA),
                new Field("Laboratorio de ejemplo", 1, Confidence.ALTA), new Field("2026-11-12", 1, Confidence.ALTA),
                Field.VACIO, Field.VACIO,
                List.of(new CertificateExtraction.Point("°C", "°C", "40 °C", "0.3", "2", false, 2, Confidence.ALTA)),
                1200, 300);

        @BeforeEach
        void conClave() {
            lenient().when(lector.available()).thenReturn(true);
            lenient().when(lector.model()).thenReturn("modelo-de-prueba");
            lenient().when(lecturas.lockAndCountReadSince(any())).thenReturn(0L);
            lenient().when(metrologia.findAllActiveUnits())
                    .thenReturn(List.of(new MeasurementUnit(celsius, UUID.randomUUID(), "°C", "grado Celsius", true)));
        }

        @Test
        @DisplayName("lo leído pasa por la regla y queda PROPUESTA, con el modelo y los tokens")
        void propuesta() {
            when(lector.read(any(), any())).thenReturn(leido);

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.PROPUESTA);
            assertThat(lectura.getModelo()).isEqualTo("modelo-de-prueba");
            assertThat(lectura.getTokensEntrada()).isEqualTo(1200);
            assertThat(lectura.getPropuesta().certificado().valor()).isEqualTo("LE-2026-0412");
            assertThat(lectura.getPropuesta().serie().coincide()).isFalse();
            assertThat(lectura.getPropuesta().incertidumbres()).singleElement()
                    .satisfies(u -> assertThat(u.idUnidad()).isEqualTo(celsius));
            // Se guarda dos veces: en curso, para el tope, y con lo que respondió.
            verify(lecturas, org.mockito.Mockito.times(2)).save(lectura);
        }

        @Test
        @DisplayName("las unidades en uso se consultan antes de la lectura que se cobra (V78)")
        void unidadesEnUsoAntes() {
            when(lector.read(any(), any())).thenReturn(leido);

            servicio.upload(subir(PDF, true));

            org.mockito.InOrder orden = org.mockito.Mockito.inOrder(metrologia, uso, lector);
            orden.verify(metrologia).findAllActiveUnits();
            orden.verify(uso).unitsInUse(patron.getId());
            orden.verify(lector).read(any(), any());
        }

        @Test
        @DisplayName("si la base falla al buscar las unidades en uso, no se lee: no se paga nada")
        void sinUnidadesNoSeLee() {
            when(uso.unitsInUse(any())).thenThrow(new IllegalStateException("sin base"));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            verify(lector, never()).read(any(), any());
            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
            assertThat(lectura.getTokensEntrada()).isNull();
        }

        @Test
        @DisplayName("lo que no es un certificado queda FALLIDA / NO_ES_CERTIFICADO, y el archivo guardado (D11)")
        void noEsCertificado() {
            when(lector.read(any(), any())).thenReturn(new CertificateExtraction(false, Field.VACIO, Field.VACIO,
                    Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO, List.of(), 900, 20));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
            assertThat(lectura.getMotivo()).isEqualTo(CertificateReadingFailure.NO_ES_CERTIFICADO);
            assertThat(lectura.getTokensEntrada()).isEqualTo(900);
            verify(archivos).saveIfAbsent(any(), any());
        }

        @Test
        @DisplayName("la IA recibe la copia sin restricciones; se guarda el original, con su huella")
        void leeLaCopiaGuardaElOriginal() {
            byte[] copia = "%PDF-1.7 copia sin restricciones".getBytes(StandardCharsets.US_ASCII);
            when(pdf.withoutRestrictions(PDF)).thenReturn(copia);
            when(lector.read(any(), any())).thenReturn(leido);

            UploadedCertificate subida = servicio.upload(subir(PDF, true));

            verify(lector).read(org.mockito.ArgumentMatchers.eq(copia), any());
            verify(archivos).saveIfAbsent(any(), org.mockito.ArgumentMatchers.eq(PDF));
            assertThat(subida.lectura().getHuella()).isEqualTo(CertificateFile.huellaDe(PDF));
        }

        @Test
        @DisplayName("si la copia no se pudo hacer ahora, FALLIDA como servicio que no respondió, y la IA no se llama")
        void copiaAhoraNo() {
            when(pdf.withoutRestrictions(any())).thenThrow(new CertificateInspectionUnavailableException(20));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
            assertThat(lectura.getMotivo()).isEqualTo(CertificateReadingFailure.SERVICIO_NO_RESPONDE);
            verify(lector, never()).read(any(), any());
        }

        @Test
        @DisplayName("si la copia sin restricciones no se puede hacer, FALLIDA y la IA no se llama")
        void copiaImposible() {
            when(pdf.withoutRestrictions(any())).thenThrow(new CertificatePdfInvalidException("no se pudo"));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
            assertThat(lectura.getMotivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
            verify(lector, never()).read(any(), any());
        }

        @Test
        @DisplayName("si el servicio no responde, FALLIDA con su motivo y no un error (D11)")
        void servicioCaido() {
            when(lector.read(any(), any())).thenThrow(new CertificateReaderException(
                    CertificateReadingFailure.SERVICIO_NO_RESPONDE, "no", null, null));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.FALLIDA);
            assertThat(lectura.getMotivo()).isEqualTo(CertificateReadingFailure.SERVICIO_NO_RESPONDE);
        }

        @Test
        @DisplayName("una respuesta que no cumple la forma queda FALLIDA / RESPUESTA_INVALIDA, con lo que costó")
        void respuestaInvalida() {
            when(lector.read(any(), any())).thenThrow(new CertificateReaderException(
                    CertificateReadingFailure.RESPUESTA_INVALIDA, "no", 1000, 50));

            CertificateReading lectura = servicio.upload(subir(PDF, true)).lectura();

            assertThat(lectura.getMotivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
            assertThat(lectura.getTokensSalida()).isEqualTo(50);
        }

        @Test
        @DisplayName("un fallo inesperado queda FALLIDA / RESPUESTA_INVALIDA, no un 500 ni «el servicio no respondió»")
        void inesperado() {
            when(lector.read(any(), any())).thenThrow(new IllegalStateException("roto"));

            assertThat(servicio.upload(subir(PDF, true)).lectura().getMotivo())
                    .isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
        }

        @Test
        @DisplayName("con el tope de la hora lleno: 429 con los segundos que faltan, sin guardar ni leer (R13)")
        void tope() {
            when(lecturas.lockAndCountReadSince(AHORA.minusSeconds(3600))).thenReturn(2L);
            when(lecturas.oldestReadSince(AHORA.minusSeconds(3600))).thenReturn(Optional.of(AHORA.minusSeconds(3000)));

            assertThatThrownBy(() -> servicio.upload(subir(PDF, true)))
                    .isInstanceOfSatisfying(CertificateReadingLimitException.class,
                            e -> assertThat(e.segundosParaReintentar()).isEqualTo(600));
            verify(archivos, never()).saveIfAbsent(any(), any());
            verify(lector, never()).read(any(), any());
        }

        @Test
        @DisplayName("una por debajo del tope sí se lee")
        void bajoElTope() {
            when(lecturas.lockAndCountReadSince(any())).thenReturn(1L);
            when(lector.read(any(), any())).thenReturn(leido);

            assertThat(servicio.upload(subir(PDF, true)).lectura().getEstado())
                    .isEqualTo(CertificateReadingState.PROPUESTA);
        }

        @Test
        @DisplayName("subir sin leer no cuenta ni mira el tope")
        void sinLeerNoCuenta() {
            servicio.upload(subir(PDF, false));

            verify(lecturas, never()).lockAndCountReadSince(any());
            verify(lector, never()).read(any(), any());
        }
    }

    @Nested
    class Confirmar {

        private CertificateReading lectura;

        @BeforeEach
        void unaLecturaSubida() {
            lectura = CertificateReading.uploaded(patron.getId(), "b".repeat(64), AHORA, null);
            lenient().when(lecturas.findByIdForUpdate(lectura.getId())).thenReturn(Optional.of(lectura));
        }

        private ConfirmCertificateCommand comando(String certificado, boolean serieConfirmada,
                                                  List<StandardUncertainty> incertidumbres) {
            return new ConfirmCertificateCommand(patron.getId(), lectura.getId(), certificado, "Otro laboratorio",
                    LocalDate.of(2026, 11, 12), VENCE.plusYears(1), "10 a 50 °C", "0,1 °C", incertidumbres,
                    serieConfirmada, null);
        }

        private List<StandardUncertainty> unaU() {
            return List.of(new StandardUncertainty(celsius, new BigDecimal("0.3"), new BigDecimal("2")));
        }

        @Test
        @DisplayName("otro número renueva: el vigente pasa a los anteriores con su PDF, y queda el de la lectura (R9)")
        void renueva() {
            ReferenceStandard guardado = servicio.confirm(comando("CAL-2", false, unaU()));

            ArgumentCaptor<PreviousCertificate> anterior = ArgumentCaptor.forClass(PreviousCertificate.class);
            verify(anteriores).save(anterior.capture());
            assertThat(anterior.getValue().certificado()).isEqualTo("CAL-1");
            assertThat(anterior.getValue().huellaCertificado()).isEqualTo(HUELLA_VIEJA);
            assertThat(anterior.getValue().reemplazado()).isEqualTo(AHORA);
            assertThat(guardado.getCertificado()).isEqualTo("CAL-2");
            assertThat(guardado.getHuellaCertificado()).isEqualTo("b".repeat(64));
            assertThat(guardado.getIncertidumbres()).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isEqualByComparingTo("0.3"));
            assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
            assertThat(lectura.getFechaConfirmado()).isEqualTo(AHORA);
            assertThat(lectura.getConfirmado().certificado()).isEqualTo("CAL-2");
            verify(lecturas).save(lectura);
        }

        @Test
        @DisplayName("el mismo número, sin espacios en los extremos, completa: no archiva y pone el PDF (D12)")
        void completa() {
            ReferenceStandard guardado = servicio.confirm(comando("  CAL-1 ", false, unaU()));

            verify(anteriores, never()).save(any());
            assertThat(guardado.getHuellaCertificado()).isEqualTo("b".repeat(64));
            assertThat(guardado.getFicha().empresaCalibradora()).isEqualTo("Otro laboratorio");
            assertThat(guardado.getIncertidumbres()).hasSize(1);
        }

        @Test
        @DisplayName("una lectura que no existe, o de otro patrón, no existe (R7)")
        void lecturaAjena() {
            CertificateReading ajena = CertificateReading.uploaded(UUID.randomUUID(), "b".repeat(64), AHORA, null);
            when(lecturas.findByIdForUpdate(ajena.getId())).thenReturn(Optional.of(ajena));

            assertThatThrownBy(() -> servicio.confirm(new ConfirmCertificateCommand(patron.getId(), ajena.getId(),
                    "CAL-2", null, null, VENCE, null, null, List.of(), false, null)))
                    .isInstanceOf(CertificateReadingNotFoundException.class);
            assertThatThrownBy(() -> servicio.confirm(new ConfirmCertificateCommand(patron.getId(), UUID.randomUUID(),
                    "CAL-2", null, null, VENCE, null, null, List.of(), false, null)))
                    .isInstanceOf(CertificateReadingNotFoundException.class);
            verify(patrones, never()).save(any());
        }

        @Test
        @DisplayName("una lectura se confirma una vez (R7)")
        void unaVez() {
            servicio.confirm(comando("CAL-2", false, List.of()));

            assertThatThrownBy(() -> servicio.confirm(comando("CAL-3", false, List.of())))
                    .isInstanceOf(CertificateReadingAlreadyConfirmedException.class);
        }

        @Test
        @DisplayName("si la serie leída no coincide, hay que confirmarla (R8)")
        void serieQueNoCoincide() {
            CertificateReading leida = CertificateReading.reading(patron.getId(), "b".repeat(64), "modelo", AHORA,
                    null);
            leida.propose(propuestaConSerie(false), 10, 10);
            when(lecturas.findByIdForUpdate(leida.getId())).thenReturn(Optional.of(leida));

            assertThatThrownBy(() -> servicio.confirm(new ConfirmCertificateCommand(patron.getId(), leida.getId(),
                    "CAL-2", null, null, VENCE, null, null, List.of(), false, null)))
                    .isInstanceOf(CertificateSerialMismatchException.class);
            verify(patrones, never()).save(any());

            servicio.confirm(new ConfirmCertificateCommand(patron.getId(), leida.getId(), "CAL-2", null, null, VENCE,
                    null, null, List.of(), true, null));
            assertThat(leida.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
        }

        @Test
        @DisplayName("si la serie leída coincide, no hace falta confirmarla")
        void serieQueCoincide() {
            CertificateReading leida = CertificateReading.reading(patron.getId(), "b".repeat(64), "modelo", AHORA,
                    null);
            leida.propose(propuestaConSerie(true), 10, 10);
            when(lecturas.findByIdForUpdate(leida.getId())).thenReturn(Optional.of(leida));

            servicio.confirm(new ConfirmCertificateCommand(patron.getId(), leida.getId(), "CAL-2", null, null, VENCE,
                    null, null, List.of(), false, null));
            assertThat(leida.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
        }

        @Test
        @DisplayName("una lectura fallida no tiene serie leída: no se exige (R8)")
        void fallidaSinSerie() {
            CertificateReading fallida = CertificateReading.reading(patron.getId(), "b".repeat(64), "modelo", AHORA,
                    null);
            fallida.fail(CertificateReadingFailure.SERVICIO_NO_RESPONDE, null, null);
            when(lecturas.findByIdForUpdate(fallida.getId())).thenReturn(Optional.of(fallida));

            servicio.confirm(new ConfirmCertificateCommand(patron.getId(), fallida.getId(), "CAL-2", null, null,
                    VENCE, null, null, List.of(), false, null));
            assertThat(fallida.getEstado()).isEqualTo(CertificateReadingState.CONFIRMADA);
        }

        @Test
        @DisplayName("un patrón retirado no recibe confirmaciones (R10)")
        void retirado() {
            ReferenceStandard retirado = patron(false);
            CertificateReading suya = CertificateReading.uploaded(retirado.getId(), "b".repeat(64), AHORA, null);
            when(patrones.findByIdForUpdate(retirado.getId())).thenReturn(Optional.of(retirado));
            when(lecturas.findByIdForUpdate(suya.getId())).thenReturn(Optional.of(suya));

            assertThatThrownBy(() -> servicio.confirm(new ConfirmCertificateCommand(retirado.getId(), suya.getId(),
                    "CAL-2", null, null, VENCE, null, null, List.of(), false, null)))
                    .isInstanceOf(ReferenceStandardRetiredException.class);
            verify(patrones, never()).save(any());
        }

        @Test
        @DisplayName("al renovar, una unidad retirada que solo declaraba el saliente no se acepta; al completar, sí")
        void unidadRetiradaDelSaliente() {
            UUID retirada = UUID.randomUUID();
            when(metrologia.findUnitById(retirada))
                    .thenReturn(Optional.of(new MeasurementUnit(retirada, UUID.randomUUID(), "°F", "grado", false)));
            ReferenceStandard conLaRetirada = ReferenceStandard.rehydrate(patron.getId(), "Termohigrómetro", null,
                    "TH-0000", "CAL-1", VENCE, ReferenceStandardSheet.VACIA, true,
                    List.of(new StandardUncertainty(retirada, new BigDecimal("0.300000"), new BigDecimal("2.00"))),
                    HUELLA_VIEJA);
            when(patrones.findByIdForUpdate(patron.getId())).thenReturn(Optional.of(conLaRetirada));
            List<StandardUncertainty> enLaRetirada =
                    List.of(new StandardUncertainty(retirada, new BigDecimal("0.3"), new BigDecimal("2")));

            assertThatThrownBy(() -> servicio.confirm(comando("CAL-2", false, enLaRetirada)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("retirada");
            verify(patrones, never()).save(any());

            ReferenceStandard completo = ReferenceStandard.rehydrate(patron.getId(), "Termohigrómetro", null,
                    "TH-0000", "CAL-1", VENCE, ReferenceStandardSheet.VACIA, true,
                    List.of(new StandardUncertainty(retirada, new BigDecimal("0.300000"), new BigDecimal("2.00"))),
                    HUELLA_VIEJA);
            when(patrones.findByIdForUpdate(patron.getId())).thenReturn(Optional.of(completo));
            assertThat(servicio.confirm(comando("CAL-1", false, enLaRetirada)).getIncertidumbres()).hasSize(1);
        }

        @Test
        @DisplayName("los eventos salen al final, con el patrón, el anterior y la lectura ya guardados")
        void eventosAlFinal() {
            servicio.confirm(comando("CAL-2", false, unaU()));

            org.mockito.InOrder orden = org.mockito.Mockito.inOrder(patrones, anteriores, lecturas, eventos);
            orden.verify(patrones).save(any());
            orden.verify(anteriores).save(any());
            orden.verify(lecturas).save(any());
            orden.verify(eventos).dispatchAll(any());
        }

        @Test
        @DisplayName("una unidad que no existe responde que no existe, y no se guarda nada")
        void unidadInexistente() {
            UUID inventada = UUID.randomUUID();
            when(metrologia.findUnitById(inventada)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> servicio.confirm(comando("CAL-2", false, List.of(
                    new StandardUncertainty(inventada, BigDecimal.ONE, new BigDecimal("2"))))))
                    .isInstanceOf(MeasurementUnitNotFoundException.class);
            verify(patrones, never()).save(any());
            verify(lecturas, never()).save(any());
        }

        @Test
        @DisplayName("U ≤ 0, k < 1 o una unidad repetida son datos inválidos")
        void datosInvalidos() {
            assertThatThrownBy(() -> servicio.confirm(comando("CAL-2", false, List.of(
                    new StandardUncertainty(celsius, BigDecimal.ZERO, new BigDecimal("2"))))))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> servicio.confirm(comando("CAL-2", false, List.of(
                    new StandardUncertainty(celsius, BigDecimal.ONE, new BigDecimal("0.5"))))))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> servicio.confirm(comando("CAL-2", false, List.of(
                    new StandardUncertainty(celsius, BigDecimal.ONE, new BigDecimal("2")),
                    new StandardUncertainty(celsius, BigDecimal.TEN, new BigDecimal("2"))))))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static CertificateProposal propuestaConSerie(boolean coincide) {
        CertificateProposal.Read<String> nada = new CertificateProposal.Read<>(null, null, false);
        return new CertificateProposal(new CertificateProposal.Serial(coincide ? "TH-0000" : "OTRA-1", 1, coincide),
                nada, nada, new CertificateProposal.Read<>(null, null, false), nada, nada, List.of());
    }
}
