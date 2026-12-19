package com.malphasos.malphasos.equipment.infrastructure.input.errors;

import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentInUseException;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentSerialTakenException;
import com.malphasos.malphasos.equipment.application.ports.output.LifeSheetPdfUnavailableException;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ExternalInterventionNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.BrandNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateTypeInOpenReportsException;
import com.malphasos.malphasos.equipment.domain.exception.ProtocolInUseException;
import com.malphasos.malphasos.equipment.domain.exception.ProtocolNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ProtocolNotFoundException;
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
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardInternalCodeTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardSerialTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CrossClientRelocationException;
import com.malphasos.malphasos.equipment.domain.exception.RelocationDuringWorkOrderException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MagnitudeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ManufacturerNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ModelNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.UnitOutsideMagnitudeException;
import com.malphasos.malphasos.equipment.domain.exception.VerificationNotFoundException;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.BrandRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.CalibrationTemplateRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.CalibrationTemplateStandardsRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ClientEquipmentRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentOverviewRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentPhotoRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ExternalInterventionRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentTypeCalibrationRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentTypeCalibrationStandardsRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentTypeProtocolRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentTypeRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.EquipmentTypeStandardsRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.InterventionRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.LifeSheetRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ManufacturerRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.MetrologyCatalogRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ModelRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ProtocolRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.ReferenceStandardRestAdapter;
import com.malphasos.malphasos.equipment.infrastructure.input.rest.StandardCertificateRestAdapter;
import com.malphasos.malphasos.location.domain.exception.CountryNotFoundException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduce las excepciones de este módulo al contrato de error del API.
 *
 * <p>Maneja también las de los módulos que este consulta —un país o un área de servicio
 * inexistentes—, porque llegan por sus controladores y de otro modo escaparían al manejador
 * transversal como un 500. Cada una lleva su propio código: el 404 dice que algo no existe, y el
 * código dice qué.
 */
@RestControllerAdvice(
        assignableTypes = {
            ManufacturerRestAdapter.class,
            BrandRestAdapter.class,
            EquipmentTypeRestAdapter.class,
            EquipmentRestAdapter.class,
            ModelRestAdapter.class,
            ClientEquipmentRestAdapter.class,
            MetrologyCatalogRestAdapter.class,
            ProtocolRestAdapter.class,
            EquipmentTypeProtocolRestAdapter.class,
            EquipmentTypeStandardsRestAdapter.class,
            EquipmentTypeCalibrationRestAdapter.class,
            EquipmentTypeCalibrationStandardsRestAdapter.class,
            // Las calibraciones compartidas, de V75.
            CalibrationTemplateRestAdapter.class,
            CalibrationTemplateStandardsRestAdapter.class,
            ReferenceStandardRestAdapter.class,
            // Las tres que faltaban: hasta el 2026-10-18, un equipo que no existe respondía 500 en su hoja
            // de vida y en su historial, porque sus errores no llegaban a este manejador.
            LifeSheetRestAdapter.class,
            InterventionRestAdapter.class,
            EquipmentOverviewRestAdapter.class,
            EquipmentPhotoRestAdapter.class,
            ExternalInterventionRestAdapter.class,
            // El certificado en PDF de un patrón y su lectura con IA (V77).
            StandardCertificateRestAdapter.class
        })
public class EquipmentControllerAdvice {

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ManufacturerNotFoundException.class)
    public EquipmentErrorResponse handleManufacturer(ManufacturerNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.MANUFACTURER_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(BrandNotFoundException.class)
    public EquipmentErrorResponse handleBrand(BrandNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.BRAND_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(EquipmentTypeNotFoundException.class)
    public EquipmentErrorResponse handleType(EquipmentTypeNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.EQUIPMENT_TYPE_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(EquipmentNotFoundException.class)
    public EquipmentErrorResponse handleEquipment(EquipmentNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.EQUIPMENT_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ModelNotFoundException.class)
    public EquipmentErrorResponse handleModel(ModelNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.MODEL_NOT_FOUND, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ClientEquipmentNotFoundException.class)
    public EquipmentErrorResponse handleUnit(ClientEquipmentNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CLIENT_EQUIPMENT_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** El país de un fabricante, que vive en el módulo de ubicación. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(CountryNotFoundException.class)
    public EquipmentErrorResponse handleCountry(CountryNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.COUNTRY_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** El área donde se instala una unidad, que vive en el módulo de clientes. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ServiceAreaNotFoundException.class)
    public EquipmentErrorResponse handleServiceArea(ServiceAreaNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.SERVICE_AREA_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Una magnitud que no existe en el catálogo metrológico. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(MagnitudeNotFoundException.class)
    public EquipmentErrorResponse handleMagnitude(MagnitudeNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.MAGNITUDE_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Una unidad de medida que no existe en el catálogo metrológico. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(MeasurementUnitNotFoundException.class)
    public EquipmentErrorResponse handleMeasurementUnit(MeasurementUnitNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.MEASUREMENT_UNIT_NOT_FOUND, List.of(ex.getMessage()));
    }

    /**
     * Una unidad que existe pero no es de la magnitud declarada.
     *
     * <p>409 y no 400 ni 404, por lo mismo que el traslado entre clientes: las dos filas existen y los
     * dos identificadores son correctos, lo que choca es la combinación. Con 404 el cliente del API
     * buscaría una unidad que sí está, y con 400 creería que el identificador está mal escrito.
     */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(UnitOutsideMagnitudeException.class)
    public EquipmentErrorResponse handleUnitOutsideMagnitude(UnitOutsideMagnitudeException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.UNIT_OUTSIDE_MAGNITUDE, List.of(ex.getMessage()));
    }

    /**
     * Un traslado que cruza de cliente.
     *
     * <p>409 y no 400: los datos que llegaron son válidos —el área existe y está abierta— y no es
     * que algo no exista. Lo que ocurre es que la operación choca con el estado actual de la
     * unidad, que ya pertenece a otro cliente. Lleva código propio para que quien llama pueda
     * distinguirlo de un dato mal formado sin leer el mensaje.
     */
    /** 409 por lo mismo que el traslado entre clientes: la unidad está en una orden sin ejecutar (V50). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(RelocationDuringWorkOrderException.class)
    public EquipmentErrorResponse handleRelocationDuringWorkOrder(RelocationDuringWorkOrderException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.RELOCATION_DURING_WORK_ORDER, List.of(ex.getMessage()));
    }

    /** 409: la unidad ya la citan reportes, su foto o la historia adicional (2026-12-05). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ClientEquipmentInUseException.class)
    public EquipmentErrorResponse handleClientEquipmentInUse(ClientEquipmentInUseException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CLIENT_EQUIPMENT_IN_USE, List.of(ex.getMessage()));
    }

    /** 409: otra unidad de ese modelo ya tiene esa serie (2026-12-05). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ClientEquipmentSerialTakenException.class)
    public EquipmentErrorResponse handleClientEquipmentSerialTaken(ClientEquipmentSerialTakenException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CLIENT_EQUIPMENT_SERIAL_TAKEN, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CrossClientRelocationException.class)
    public EquipmentErrorResponse handleCrossClientRelocation(CrossClientRelocationException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CROSS_CLIENT_RELOCATION, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ProtocolNotFoundException.class)
    public EquipmentErrorResponse handleProtocol(ProtocolNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.PROTOCOL_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Otro protocolo vigente ya tiene ese nombre, sin contar mayúsculas ni tildes. */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ProtocolNameTakenException.class)
    public EquipmentErrorResponse handleProtocolNameTaken(ProtocolNameTakenException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.PROTOCOL_NAME_TAKEN, List.of(ex.getMessage()));
    }

    /** Un protocolo que se quiere retirar mientras lo usan tipos de equipo vigentes. */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ProtocolInUseException.class)
    public EquipmentErrorResponse handleProtocolInUse(ProtocolInUseException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.PROTOCOL_IN_USE, List.of(ex.getMessage()));
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ReferenceStandardNotFoundException.class)
    public EquipmentErrorResponse handleReferenceStandard(ReferenceStandardNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.REFERENCE_STANDARD_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** La verificación no existe en ese tipo de equipo, aunque el tipo sí. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(VerificationNotFoundException.class)
    public EquipmentErrorResponse handleVerification(VerificationNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.VERIFICATION_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** El parámetro no existe en la plantilla de calibración de ese tipo, aunque el tipo sí. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(CalibrationParameterNotFoundException.class)
    public EquipmentErrorResponse handleCalibrationParameter(CalibrationParameterNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CALIBRATION_PARAMETER_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** La calibración no existe (V75). */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(CalibrationTemplateNotFoundException.class)
    public EquipmentErrorResponse handleCalibrationTemplate(CalibrationTemplateNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CALIBRATION_TEMPLATE_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Otra calibración vigente ya tiene ese nombre, sin contar mayúsculas ni espacios de los bordes (V75). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CalibrationTemplateNameTakenException.class)
    public EquipmentErrorResponse handleCalibrationTemplateNameTaken(CalibrationTemplateNameTakenException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CALIBRATION_TEMPLATE_NAME_TAKEN, List.of(ex.getMessage()));
    }

    /**
     * Un tipo con borradores de calibración abiertos con datos no entra ni sale de una calibración, ni se retira la
     * que lo calibra (V75, E6). 409: los datos son válidos, lo que choca es el estado de esos reportes.
     */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CalibrationTemplateTypeInOpenReportsException.class)
    public EquipmentErrorResponse handleCalibrationTemplateTypeInOpenReports(
            CalibrationTemplateTypeInOpenReportsException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.CALIBRATION_TEMPLATE_TYPE_IN_OPEN_REPORTS, List.of(ex.getMessage()));
    }

    /** La intervención externa no existe, o no es de ese equipo. */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(ExternalInterventionNotFoundException.class)
    public EquipmentErrorResponse handleExternalIntervention(ExternalInterventionNotFoundException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.EXTERNAL_INTERVENTION_NOT_FOUND, List.of(ex.getMessage()));
    }

    /** Otro equipo patrón vigente ya tiene esa serie. */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ReferenceStandardSerialTakenException.class)
    public EquipmentErrorResponse handleReferenceStandardSerialTaken(ReferenceStandardSerialTakenException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.REFERENCE_STANDARD_SERIAL_TAKEN, List.of(ex.getMessage()));
    }

    /** Otro equipo patrón vigente ya tiene ese código interno. */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(ReferenceStandardInternalCodeTakenException.class)
    public EquipmentErrorResponse handleReferenceStandardInternalCodeTaken(
            ReferenceStandardInternalCodeTakenException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.REFERENCE_STANDARD_INTERNAL_CODE_TAKEN, List.of(ex.getMessage()));
    }

    /** Gotenberg no respondió: no es culpa de lo pedido, y se puede volver a intentar. */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ExceptionHandler(LifeSheetPdfUnavailableException.class)
    public EquipmentErrorResponse handleLifeSheetPdfUnavailable(LifeSheetPdfUnavailableException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.LIFE_SHEET_PDF_UNAVAILABLE, List.of(ex.getMessage()));
    }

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

    /** 413, como el tope de la subida: lo atiende también {@link StandardCertificateUploadAdvice}. */
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    @ExceptionHandler(CertificatePdfTooLargeException.class)
    public EquipmentErrorResponse handleCertificatePdfTooLarge(CertificatePdfTooLargeException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_TOO_LARGE, List.of(ex.getMessage()));
    }

    /** Se pidió leer y el servidor no tiene clave (V77, R1). */
    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(CertificateReaderUnavailableException.class)
    public EquipmentErrorResponse handleCertificateReaderUnavailable(CertificateReaderUnavailableException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_READER_UNAVAILABLE, List.of(ex.getMessage()));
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

    /** Las reglas de los agregados y de los servicios llegan como esto. */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(IllegalArgumentException.class)
    public EquipmentErrorResponse handleInvalidData(IllegalArgumentException ex) {
        return EquipmentErrorResponse.of(
                EquipmentErrorCatalog.INVALID_EQUIPMENT_DATA, List.of(ex.getMessage()));
    }
}
