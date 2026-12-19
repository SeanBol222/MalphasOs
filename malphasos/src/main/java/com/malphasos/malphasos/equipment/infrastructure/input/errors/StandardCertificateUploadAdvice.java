package com.malphasos.malphasos.equipment.infrastructure.input.errors;

import com.malphasos.malphasos.equipment.infrastructure.input.rest.StandardCertificateRestAdapter;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * El tope de la subida, dicho con el código del certificado (V77): un PDF de más de 20 MB que el servidor corta antes
 * de que llegue al servicio responde igual que uno que el servicio rechaza, 413 {@code ERR_EQUIPMENT_033}.
 *
 * <p>Va aparte de {@link EquipmentControllerAdvice} para no cambiarle el código al tope de las demás subidas del
 * módulo —la foto de un equipo—, que no son certificados. Solo llega aquí porque la subida se lee al resolver el
 * argumento del controlador ({@code spring.servlet.multipart.resolve-lazily}): leída antes, en el
 * {@code DispatcherServlet}, la excepción no tiene controlador y ningún advice acotado la vería.
 */
@RestControllerAdvice(assignableTypes = StandardCertificateRestAdapter.class)
public class StandardCertificateUploadAdvice {

    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public EquipmentErrorResponse handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return EquipmentErrorResponse.of(EquipmentErrorCatalog.CERTIFICATE_PDF_TOO_LARGE,
                List.of("El PDF de un certificado pesa como mucho 20 MB"));
    }
}
