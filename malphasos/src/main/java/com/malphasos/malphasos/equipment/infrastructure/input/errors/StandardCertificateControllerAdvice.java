package com.malphasos.malphasos.equipment.infrastructure.input.errors;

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
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardRetiredException;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.StandardCertificateRestAdapter;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Los errores propios del certificado en PDF de un patrón y de su lectura con IA (V77), con el cuerpo de error del
 * módulo. Va aparte de {@link EquipmentControllerAdvice}, que también atiende a este controlador en lo que comparte con
 * el resto del módulo, para que sus códigos no se cuelen en las demás operaciones del contrato ni cambien el tope de las
 * demás subidas —la foto de un equipo—.
 *
 * <p>El tope de la subida solo llega aquí porque la subida se lee al resolver el argumento del controlador
 * ({@code spring.servlet.multipart.resolve-lazily}): leída antes, en el {@code DispatcherServlet}, la excepción no
 * tiene controlador y ningún advice acotado la vería.
 */
@RestControllerAdvice(assignableTypes = StandardCertificateRestAdapter.class)
public class StandardCertificateControllerAdvice {

    /** Un patrón retirado no recibe certificados ni archivos (V77). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ReferenceStandardRetiredException.class)
    public EquipmentErrorResponse handleReferenceStandardRetired(ReferenceStandardRetiredException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.REFERENCE_STANDARD_RETIRED, List.of(ex.getMessage()));
    }

    /** No es un PDF, está vacío, cifrado o no se puede abrir (V77). */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(CertificatePdfInvalidException.class)
    public EquipmentErrorResponse handleCertificatePdfInvalid(CertificatePdfInvalidException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_INVALID, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(CertificatePdfTooManyPagesException.class)
    public EquipmentErrorResponse handleCertificatePdfTooManyPages(CertificatePdfTooManyPagesException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_TOO_MANY_PAGES, List.of(ex.getMessage()));
    }

    /** 413, como el tope de la subida: también el tope de la subida, abajo. */
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    @ExceptionHandler(CertificatePdfTooLargeException.class)
    public EquipmentErrorResponse handleCertificatePdfTooLarge(CertificatePdfTooLargeException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_TOO_LARGE, List.of(ex.getMessage()));
    }

    /**
     * El PDF no se pudo revisar ahora, y no por el archivo: la cola de revisiones está llena, la espera se acabó o el
     * proceso que lo abre no arrancó (V77). 503 con {@code Retry-After} en segundos, y otro código que el 031: la
     * pantalla ofrece volver a intentarlo con el mismo archivo en vez de pedir otro.
     */
    @ExceptionHandler(CertificateInspectionUnavailableException.class)
    public ResponseEntity<EquipmentErrorResponse> handleCertificateInspectionUnavailable(
            CertificateInspectionUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.segundosParaReintentar()))
                .body(EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_INSPECTION_UNAVAILABLE,
                        List.of(ex.getMessage())));
    }

    /** Se pidió leer y el servidor no tiene clave (V77, R1). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CertificateReaderUnavailableException.class)
    public EquipmentErrorResponse handleCertificateReaderUnavailable(CertificateReaderUnavailableException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_READER_UNAVAILABLE, List.of(ex.getMessage()));
    }

    /** Ya se leyeron las de la última hora (V77, R13): 429 con {@code Retry-After} en segundos. */
    @ExceptionHandler(CertificateReadingLimitException.class)
    public ResponseEntity<EquipmentErrorResponse> handleCertificateReadingLimit(CertificateReadingLimitException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.segundosParaReintentar()))
                .body(EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_READING_LIMIT,
                        List.of(ex.getMessage())));
    }

    /** La lectura no existe o es de otro patrón (V77). */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(CertificateReadingNotFoundException.class)
    public EquipmentErrorResponse handleCertificateReadingNotFound(CertificateReadingNotFoundException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_READING_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CertificateReadingAlreadyConfirmedException.class)
    public EquipmentErrorResponse handleCertificateReadingAlreadyConfirmed(
            CertificateReadingAlreadyConfirmedException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CERTIFICATE_READING_ALREADY_CONFIRMED, List.of(ex.getMessage()));
    }

    /** La serie leída no es la del patrón y nadie dijo que la comparó (V77, R8). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CertificateSerialMismatchException.class)
    public EquipmentErrorResponse handleCertificateSerialMismatch(CertificateSerialMismatchException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_SERIAL_MISMATCH, List.of(ex.getMessage()));
    }

    /** La huella no es de un PDF de ese patrón (V77, R11). */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(CertificateFileNotFoundException.class)
    public EquipmentErrorResponse handleCertificateFileNotFound(CertificateFileNotFoundException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_FILE_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Un PDF de más de 20 MB que el servidor corta antes del servicio responde igual que uno que el servicio rechaza. */
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public EquipmentErrorResponse handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_TOO_LARGE,
                List.of("El PDF de un certificado pesa como mucho 20 MB"));
    }
}
