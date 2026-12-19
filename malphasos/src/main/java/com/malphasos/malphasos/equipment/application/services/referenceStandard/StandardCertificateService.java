package com.malphasos.malphasos.equipment.application.services.referenceStandard;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificatePdf;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.exception.CertificateFileNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooLargeException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooManyPagesException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReaderUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateSerialMismatchException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardRetiredException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReplacedCertificate;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Los certificados en PDF de los equipos patrón (V77, 2026-12-19): el del vigente, guardado con el patrón, y los
 * anteriores, que salen al renovar. El certificado vigente sigue en el patrón, donde lo leen reportes y órdenes.
 *
 * <p><b>Subir no es una sola transacción, a propósito</b>: leer con IA puede tardar dos minutos, y una transacción
 * abierta ese tiempo retendría una conexión de la base. El archivo y la lectura se guardan en una; la IA lee fuera; lo
 * que respondió se guarda en otra.
 */
@Service
@RequiredArgsConstructor
public class StandardCertificateService implements StandardCertificateServicePort {

    private static final byte[] CABECERA_PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final CertificateFilePort certificateFilePort;
    private final PreviousCertificatePort previousCertificatePort;
    private final PersonCommunicationPort personCommunicationPort;
    private final ReferenceStandardPersistencePort referenceStandardPersistencePort;
    private final MetrologyCatalogPersistencePort metrologyCatalogPersistencePort;
    private final CertificateReadingPort certificateReadingPort;
    private final CertificatePdfPort certificatePdfPort;
    private final CertificateReaderPort certificateReaderPort;
    private final EventDispatcherPort eventDispatcherPort;
    private final TransactionOperations transacciones;
    private final Clock reloj;

    @Override
    public boolean readingAvailable() {
        return certificateReaderPort.available();
    }

    /**
     * El orden importa: lo que no se puede subir se rechaza antes de guardar nada y antes de que nada salga (R2), y
     * pedir leer sin clave se rechaza antes de guardar (R1).
     */
    @Override
    public UploadedCertificate upload(UploadCertificateCommand command) {
        ReferenceStandard patron = patron(command.idPatron());
        if (!patron.isEstadoActivo()) {
            throw new ReferenceStandardRetiredException(patron.getNombre());
        }

        byte[] contenido = command.contenido();
        int paginas = exigirPdf(contenido);

        if (command.leer() && !certificateReaderPort.available()) {
            throw new CertificateReaderUnavailableException();
        }

        UUID operador = operadorDe(command.sesion());
        Instant ahora = Instant.now(reloj);
        CertificateFile archivo = new CertificateFile(CertificateFile.huellaDe(contenido),
                CertificateFile.sanitizeName(command.nombreArchivo()), paginas, contenido.length, ahora, operador);

        if (!command.leer()) {
            CertificateReading lectura = CertificateReading.uploaded(patron.getId(), archivo.huella(), ahora, operador);

            return guardar(archivo, contenido, lectura);
        }

        // Sin clave no se llega aquí. Con ella, la lectura con IA entra con su adaptador.
        throw new CertificateReaderUnavailableException();
    }

    /**
     * En una transacción, con la fila de la lectura bloqueada (R7): de dos confirmaciones a la vez, la segunda espera
     * y la encuentra confirmada. Las comprobaciones van en el orden de la tabla de errores del diseño.
     */
    @Override
    @Transactional
    public ReferenceStandard confirm(ConfirmCertificateCommand command) {
        ReferenceStandard patron = patron(command.idPatron());
        CertificateReading lectura = certificateReadingPort.findByIdForUpdate(command.idLectura())
                .filter(suya -> suya.getIdPatron().equals(patron.getId()))
                .orElseThrow(() -> new CertificateReadingNotFoundException(command.idLectura()));

        if (lectura.getEstado() == CertificateReadingState.CONFIRMADA) {
            throw new CertificateReadingAlreadyConfirmedException(lectura.getId());
        }
        if (lectura.exigeConfirmarSerie() && !command.serieConfirmada()) {
            throw new CertificateSerialMismatchException(lectura.getPropuesta().serie().valor(), patron.getSerie());
        }
        if (!patron.isEstadoActivo()) {
            throw new ReferenceStandardRetiredException(patron.getNombre());
        }

        StandardUncertaintyUnits.require(metrologyCatalogPersistencePort, command.incertidumbres(), patron);

        Optional<ReplacedCertificate> saliente = patron.attachCertificate(command.certificado(),
                command.empresaCalibradora(), command.fechaCalibracion(), command.vencimientoCertificado(),
                command.rango(), command.resolucion(), lectura.getHuella());
        patron.declareUncertainties(command.incertidumbres());

        Instant ahora = Instant.now(reloj);
        ReferenceStandard guardado = referenceStandardPersistencePort.save(patron);
        eventDispatcherPort.dispatchAll(patron.pullEvents());
        saliente.ifPresent(certificado -> previousCertificatePort.save(
                PreviousCertificate.of(patron.getId(), certificado, ahora)));

        lectura.confirm(new ConfirmedCertificate(lectura.getId(), command.certificado(), command.empresaCalibradora(),
                        command.fechaCalibracion(), command.vencimientoCertificado(), command.rango(),
                        command.resolucion(), command.incertidumbres(), command.serieConfirmada()),
                operadorDe(command.sesion()), ahora);
        certificateReadingPort.save(lectura);

        return guardado;
    }

    /**
     * Tres consultas por lote, sean cuantos sean los patrones: los anteriores, los archivos y los nombres de quienes
     * subieron los vigentes (decidido en el diseño: el listado no hace una consulta por patrón).
     */
    @Override
    @Transactional(readOnly = true)
    public Map<UUID, StandardCertificates> certificatesOf(Collection<ReferenceStandard> patrones) {
        if (patrones.isEmpty()) {
            return Map.of();
        }

        Map<UUID, List<PreviousCertificate>> anteriores = previousCertificatePort.findByStandards(
                patrones.stream().map(ReferenceStandard::getId).toList());

        Set<String> huellas = new HashSet<>();
        patrones.stream().map(ReferenceStandard::getHuellaCertificado).filter(Objects::nonNull).forEach(huellas::add);
        anteriores.values().stream().flatMap(List::stream).map(PreviousCertificate::huellaCertificado)
                .filter(Objects::nonNull).forEach(huellas::add);

        Map<String, CertificateFile> archivos = huellas.isEmpty() ? Map.of() : certificateFilePort.findByHuellas(huellas);

        Set<UUID> operadores = new HashSet<>();
        patrones.stream().map(ReferenceStandard::getHuellaCertificado).filter(Objects::nonNull).map(archivos::get)
                .filter(Objects::nonNull).map(CertificateFile::idOperador).filter(Objects::nonNull)
                .forEach(operadores::add);
        Map<UUID, String> nombres = operadores.isEmpty() ? Map.of() : personCommunicationPort.namesOf(operadores);

        Map<UUID, StandardCertificates> porPatron = new HashMap<>();
        for (ReferenceStandard patron : patrones) {
            CertificateFile vigente = patron.getHuellaCertificado() == null
                    ? null : archivos.get(patron.getHuellaCertificado());
            List<StandardCertificates.Previous> suyos = anteriores.getOrDefault(patron.getId(), List.of()).stream()
                    .map(anterior -> new StandardCertificates.Previous(anterior,
                            anterior.huellaCertificado() == null ? null : archivos.get(anterior.huellaCertificado())))
                    .toList();

            if (vigente == null && suyos.isEmpty()) {
                continue;
            }

            porPatron.put(patron.getId(), new StandardCertificates(vigente,
                    vigente == null || vigente.idOperador() == null ? null : nombres.get(vigente.idOperador()), suyos));
        }

        return porPatron;
    }

    /**
     * Una huella mal formada es un dato inválido; una que no es de este patrón no existe para él, aunque el archivo
     * exista para otro (R11). Se mira lo barato primero: el vigente, luego los anteriores y las lecturas.
     */
    @Override
    @Transactional(readOnly = true)
    public CertificatePdf pdfOf(UUID idPatron, String huella) {
        CertificateFile.requireHuella(huella);
        ReferenceStandard patron = patron(idPatron);

        boolean suyo = huella.equals(patron.getHuellaCertificado())
                || previousCertificatePort.existsWithFile(patron.getId(), huella)
                || certificateReadingPort.existsForStandardWithFile(patron.getId(), huella);
        if (!suyo) {
            throw new CertificateFileNotFoundException(huella);
        }

        CertificateFile archivo = certificateFilePort.findByHuella(huella)
                .orElseThrow(() -> new CertificateFileNotFoundException(huella));
        byte[] contenido = certificateFilePort.contentOf(huella)
                .orElseThrow(() -> new CertificateFileNotFoundException(huella));

        return new CertificatePdf(archivo, contenido);
    }

    /** El archivo, si no estaba, y la lectura, juntos. Devuelve el archivo tal como quedó guardado (R4). */
    private UploadedCertificate guardar(CertificateFile archivo, byte[] contenido, CertificateReading lectura) {
        return transacciones.execute(estado -> {
            certificateFilePort.saveIfAbsent(archivo, contenido);
            certificateReadingPort.save(lectura);

            return new UploadedCertificate(lectura,
                    certificateFilePort.findByHuella(archivo.huella()).orElse(archivo));
        });
    }

    /**
     * R2: hasta 20 MB, empieza por {@code %PDF-}, se abre, no está cifrado y tiene de 1 a 30 páginas. El tipo que dice
     * el navegador no se cree: se miran los bytes. Lo barato primero, para no abrir lo que ya se sabe que no sirve.
     */
    private int exigirPdf(byte[] contenido) {
        if (contenido == null || contenido.length == 0) {
            throw new CertificatePdfInvalidException("esta vacio");
        }
        if (contenido.length > CertificateFile.MAXIMO_BYTES) {
            throw new CertificatePdfTooLargeException();
        }
        if (!empiezaComoPdf(contenido)) {
            throw new CertificatePdfInvalidException("no empieza como un PDF");
        }

        int paginas = certificatePdfPort.countPages(contenido);
        if (paginas > CertificateFile.MAXIMO_PAGINAS) {
            throw new CertificatePdfTooManyPagesException(paginas, CertificateFile.MAXIMO_PAGINAS);
        }
        if (paginas < 1) {
            throw new CertificatePdfInvalidException("no tiene paginas");
        }

        return paginas;
    }

    private static boolean empiezaComoPdf(byte[] contenido) {
        if (contenido.length < CABECERA_PDF.length) {
            return false;
        }
        for (int i = 0; i < CABECERA_PDF.length; i++) {
            if (contenido[i] != CABECERA_PDF[i]) {
                return false;
            }
        }

        return true;
    }

    private ReferenceStandard patron(UUID id) {
        return referenceStandardPersistencePort.findById(id).orElseThrow(() -> new ReferenceStandardNotFoundException(id));
    }

    /**
     * Quién tiene la sesión, si tiene ficha. El SuperUsuario no la tiene —se crea a mano en Keycloak— y queda nulo,
     * como en la aprobación en sitio. Preguntando y no capturando: la excepción de «no existe» dejaría la transacción
     * para deshacer.
     */
    private UUID operadorDe(UUID sesion) {
        return sesion != null && personCommunicationPort.exists(sesion) ? sesion : null;
    }
}
