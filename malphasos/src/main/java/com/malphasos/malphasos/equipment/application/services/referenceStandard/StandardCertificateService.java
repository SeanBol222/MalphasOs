package com.malphasos.malphasos.equipment.application.services.referenceStandard;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificatePdf;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificateReadingPolicy;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderException;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardUsagePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.exception.CertificateFileNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooLargeException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfTooManyPagesException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReaderUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingLimitException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CertificateSerialMismatchException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardRetiredException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposalRule;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReplacedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
@Service
@RequiredArgsConstructor
public class StandardCertificateService implements StandardCertificateServicePort {

    /** La ventana del tope de lecturas: la última hora. */
    private static final Duration VENTANA_DEL_TOPE = Duration.ofHours(1);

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
    private final CertificateReadingPolicy certificateReadingPolicy;
    private final ReferenceStandardUsagePort referenceStandardUsagePort;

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

        UploadedCertificate subida = reservar(patron, archivo, contenido, operador, ahora);
        CertificateReading lectura = subida.lectura();
        leer(lectura, patron, contenido, archivo.paginas());
        transacciones.executeWithoutResult(estado -> certificateReadingPort.save(lectura));

        return new UploadedCertificate(lectura, subida.archivo());
    }

    /**
     * Con el candado del tope tomado (R13): si ya se leyeron las de la última hora, 429 sin guardar nada; si no, el
     * archivo y una lectura en curso, con el modelo puesto, que cuenta para el tope mientras la IA lee.
     */
    private UploadedCertificate reservar(
            ReferenceStandard patron, CertificateFile archivo, byte[] contenido, UUID operador, Instant ahora) {
        return transacciones.execute(estado -> {
            Instant desde = ahora.minus(VENTANA_DEL_TOPE);
            if (certificateReadingPort.lockAndCountReadSince(desde) >= certificateReadingPolicy.maximoPorHora()) {
                long segundos = certificateReadingPort.oldestReadSince(desde)
                        .map(masAntigua -> Duration.between(ahora, masAntigua.plus(VENTANA_DEL_TOPE)).toSeconds())
                        .orElse(VENTANA_DEL_TOPE.toSeconds());
                throw new CertificateReadingLimitException(certificateReadingPolicy.maximoPorHora(),
                        Math.max(1, segundos));
            }

            CertificateReading lectura = CertificateReading.reading(patron.getId(), archivo.huella(),
                    certificateReaderPort.model(), ahora, operador);
            certificateFilePort.saveIfAbsent(archivo, contenido);
            certificateReadingPort.save(lectura);

            return new UploadedCertificate(lectura,
                    certificateFilePort.findByHuella(archivo.huella()).orElse(archivo));
        });
    }

    /**
     * La IA lee fuera de toda transacción, y lo que responde pasa por la regla del servidor (D10). Que no pueda no es
     * un error HTTP (D11): la lectura queda FALLIDA con su motivo. En el registro, la lectura, la duración y los
     * tokens; nunca el contenido ni la clave.
     */
    private void leer(CertificateReading lectura, ReferenceStandard patron, byte[] contenido, int paginas) {
        long inicio = System.nanoTime();
        try {
            // Todo lo que se consulta en la base va antes de la lectura, que se cobra: un fallo de la base después
            // tiraría lo ya pagado. La U se propone en las unidades en que el patrón se usa (V78).
            List<UnitOption> unidades = unidadesParaLeer();
            Set<UUID> enUso = referenceStandardUsagePort.unitsInUse(patron.getId());
            CertificateExtraction leido = certificateReaderPort.read(paraLeer(contenido), unidades);
            Optional<CertificateProposal> propuesta = CertificateProposalRule.propose(leido, patron.getSerie(),
                    unidades, enUso, paginas, LocalDate.now(reloj));

            if (propuesta.isPresent()) {
                lectura.propose(propuesta.get(), leido.tokensEntrada(), leido.tokensSalida());
            } else {
                lectura.fail(CertificateReadingFailure.NO_ES_CERTIFICADO, leido.tokensEntrada(),
                        leido.tokensSalida());
            }
        } catch (CertificateReaderException noPudo) {
            lectura.fail(noPudo.motivo(), noPudo.tokensEntrada(), noPudo.tokensSalida());
        } catch (RuntimeException inesperado) {
            // Un error de programación no se disfraza de «el servicio no respondió»: queda la traza para buscarlo, y
            // la excepción no lleva ni el PDF ni la clave.
            log.error("La lectura de certificado {} falló de forma inesperada", lectura.getId(), inesperado);
            lectura.fail(CertificateReadingFailure.RESPUESTA_INVALIDA, null, null);
        }

        log.info("Lectura de certificado {} con {}: {}{} en {} ms, {} tokens de entrada y {} de salida",
                lectura.getId(), lectura.getModelo(), lectura.getEstado(),
                lectura.getMotivo() == null ? "" : " (" + lectura.getMotivo() + ")",
                Duration.ofNanos(System.nanoTime() - inicio).toMillis(), lectura.getTokensEntrada(),
                lectura.getTokensSalida());
    }

    /**
     * En una transacción, con la fila de la lectura bloqueada (R7): de dos confirmaciones a la vez, la segunda espera
     * y la encuentra confirmada. Las comprobaciones van en el orden de la tabla de errores del diseño.
     */
    @Override
    @Transactional
    public ReferenceStandard confirm(ConfirmCertificateCommand command) {
        // Con la fila del patrón bloqueada, además de la de la lectura: dos confirmaciones de lecturas distintas a la
        // vez archivarían dos veces el mismo certificado saliente y perderían uno.
        ReferenceStandard patron = referenceStandardPersistencePort.findByIdForUpdate(command.idPatron())
                .orElseThrow(() -> new ReferenceStandardNotFoundException(command.idPatron()));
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

        Optional<ReplacedCertificate> saliente = patron.attachCertificate(command.certificado(),
                command.empresaCalibradora(), command.fechaCalibracion(), command.vencimientoCertificado(),
                command.rango(), command.resolucion(), lectura.getHuella());
        // Después de poner el certificado: al renovar, las incertidumbres del saliente ya no están, y una unidad
        // retirada que solo declaraba él no pasa por «ya la declaraba».
        StandardUncertaintyUnits.require(metrologyCatalogPersistencePort, command.incertidumbres(), patron);
        patron.declareUncertainties(command.incertidumbres());

        Instant ahora = Instant.now(reloj);
        ReferenceStandard guardado = referenceStandardPersistencePort.save(patron);
        saliente.ifPresent(certificado -> previousCertificatePort.save(
                PreviousCertificate.of(patron.getId(), certificado, ahora)));

        lectura.confirm(new ConfirmedCertificate(lectura.getId(), command.certificado(), command.empresaCalibradora(),
                        command.fechaCalibracion(), command.vencimientoCertificado(), command.rango(),
                        command.resolucion(), command.incertidumbres(), command.serieConfirmada()),
                operadorDe(command.sesion()), ahora);
        certificateReadingPort.save(lectura);

        // Los eventos salen al final, con todo guardado: el anterior y la lectura también.
        eventDispatcherPort.dispatchAll(patron.pullEvents());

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

    /**
     * La API de lectura solo admite PDF sin cifrar: una copia en memoria sin las restricciones del dueño. Lo que se
     * guarda es el original, con su huella. Si la copia no se puede hacer por el archivo, la lectura queda fallida
     * con la respuesta inválida; si es porque la revisión no se pudo hacer ahora —la cola llena, o el proceso que la
     * hace no arrancó—, queda fallida como un servicio que no respondió, que se puede reintentar. En los dos casos no
     * se envía nada a leer.
     */
    private byte[] paraLeer(byte[] contenido) {
        try {
            return certificatePdfPort.withoutRestrictions(contenido);
        } catch (CertificatePdfInvalidException noSePudo) {
            throw new CertificateReaderException(CertificateReadingFailure.RESPUESTA_INVALIDA,
                    "No se pudo preparar el PDF para leerlo", null, null);
        } catch (CertificateInspectionUnavailableException ahoraNo) {
            throw new CertificateReaderException(CertificateReadingFailure.SERVICIO_NO_RESPONDE,
                    "No se pudo preparar el PDF para leerlo ahora", null, null);
        }
    }

    /**
     * Las unidades vigentes, cada una con su magnitud en la etiqueta: el símbolo solo no identifica una unidad (V10
     * siembra «%» en dos magnitudes).
     */
    private List<UnitOption> unidadesParaLeer() {
        Map<UUID, String> magnitudes = new HashMap<>();
        metrologyCatalogPersistencePort.findAllMagnitudes()
                .forEach(magnitud -> magnitudes.put(magnitud.id(), magnitud.nombre()));

        return metrologyCatalogPersistencePort.findAllActiveUnits().stream()
                .map(unidad -> UnitOption.of(unidad.id(), unidad.simbolo(), magnitudes.get(unidad.magnitudId()),
                        unidad.magnitudId(), unidad.factorConversion()))
                .toList();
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
            throw new CertificatePdfInvalidException("está vacío");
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
            throw new CertificatePdfInvalidException("no tiene páginas");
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
