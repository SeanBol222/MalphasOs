package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificatePdf;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.infrastructure.input.errors.EquipmentErrorResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.ConfirmCertificateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CertificateReadingAvailabilityResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CertificateReadingResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.ReferenceStandardResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.security.CertificateVisibility;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * El certificado en PDF de un equipo patrón y su lectura con IA (V77, 2026-12-19). Subir, leer y confirmar piden
 * {@code equipment-certificate.write}, que solo tienen los administradores: cada lectura cuesta y lo confirmado cambia
 * la incertidumbre con la que se calibra. Saber si el servidor lee es de cualquiera que vea el catálogo.
 *
 * <p>Las escrituras responden {@code Cache-Control: no-store} (R14): la propuesta es del momento y no se guarda en
 * ninguna caché.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/reference-standards")
@Tag(name = "StandardCertificate", description = "El certificado en PDF de un equipo patron y su lectura con IA")
public class StandardCertificateRestAdapter {

    private final StandardCertificateServicePort standardCertificateServicePort;
    private final CertificateVisibility certificateVisibility;

    @Operation(summary = "Si este servidor lee certificados",
            description = "Sin clave no lee: se puede subir el PDF y escribir los datos a mano.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/certificate-reading")
    public CertificateReadingAvailabilityResponse availability() {
        return new CertificateReadingAvailabilityResponse(standardCertificateServicePort.readingAvailable(),
                CertificateFile.MAXIMO_BYTES, CertificateFile.MAXIMO_PAGINAS);
    }

    @Operation(summary = "Subir el PDF del certificado y, si se pide, leerlo",
            description = "Solo un PDF que se abra, sin cifrar, de 1 a 30 paginas y hasta 20 MB; el tipo se mira en"
                    + " los bytes. Que la IA no pueda no es un error: la lectura queda FALLIDA con su motivo y el"
                    + " archivo guardado. 409 si se pide leer y el servidor no tiene clave; 429 si ya se leyeron"
                    + " las de la ultima hora; 503 ERR_EQUIPMENT_040 si el PDF no se pudo revisar ahora, y no por el"
                    + " archivo: se vuelve a intentar con el mismo pasados los segundos de Retry-After.")
    @ApiResponse(responseCode = "201", description = "La lectura: SUBIDA, PROPUESTA o FALLIDA",
            content = @Content(schema = @Schema(implementation = CertificateReadingResponse.class)))
    @ApiResponse(responseCode = "503", description = "ERR_EQUIPMENT_040: el PDF no se pudo revisar ahora (la cola de"
            + " revisiones llena, la espera acabada o el proceso que lo abre sin arrancar); nada se guardo ni se leyo",
            headers = @Header(name = HttpHeaders.RETRY_AFTER, description = "Segundos hasta volver a intentarlo",
                    schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = EquipmentErrorResponse.class)))
    @PreAuthorize("hasAuthority('equipment-certificate.write')")
    @PostMapping(path = "/{id}/certificate-readings", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CertificateReadingResponse> upload(
            @Parameter(description = "Identificador del equipo patron") @PathVariable UUID id,
            @RequestPart("archivo") MultipartFile archivo,
            @Parameter(description = "Si la IA lo lee; por defecto, si")
            @RequestParam(name = "leer", defaultValue = "true") boolean leer,
            Authentication autenticacion) {
        byte[] contenido;
        try {
            contenido = archivo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el archivo subido", e);
        }

        var subida = standardCertificateServicePort.upload(new UploadCertificateCommand(
                id, contenido, archivo.getOriginalFilename(), leer, sesion(autenticacion)));

        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(CertificateReadingResponse.from(subida));
    }

    @Operation(summary = "Confirmar lo leido",
            description = "Mismo numero que el vigente: completa. Otro numero: renueva, y el vigente pasa a los"
                    + " anteriores con su PDF. La lectura se confirma una vez.")
    @PreAuthorize("hasAuthority('equipment-certificate.write')")
    @PostMapping("/{id}/certificates")
    public ResponseEntity<ReferenceStandardResponse> confirm(
            @Parameter(description = "Identificador del equipo patron") @PathVariable UUID id,
            @Valid @RequestBody ConfirmCertificateRequest request, Authentication autenticacion) {
        ReferenceStandard patron = standardCertificateServicePort.confirm(new ConfirmCertificateCommand(id,
                request.idLectura(), request.certificado(), request.empresaCalibradora(), request.fechaCalibracion(),
                request.vencimientoCertificado(), request.rango(), request.resolucion(), request.toUncertainties(),
                Boolean.TRUE.equals(request.serieConfirmada()), sesion(autenticacion)));

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ReferenceStandardResponse.from(patron,
                certificateVisibility.puedeVer(autenticacion)
                        ? standardCertificateServicePort.certificatesOf(List.of(patron)).get(patron.getId())
                        : null));
    }

    @Operation(summary = "El PDF de un certificado del patron",
            description = "El vigente, el de un certificado anterior o el de una lectura suya. 404 si esa huella no"
                    + " es de este patron; 400 si no tiene forma de huella.")
    @PreAuthorize("hasAuthority('equipment-certificate.read')")
    @GetMapping(path = "/{id}/certificates/{huella}", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(
            @Parameter(description = "Identificador del equipo patron") @PathVariable UUID id,
            @Parameter(description = "SHA-256 del PDF, en hexadecimal") @PathVariable String huella) {
        CertificatePdf pdf = standardCertificateServicePort.pdfOf(id, huella);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposicion(pdf.archivo().nombre()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(pdf.contenido());
    }

    /**
     * {@code inline}, con el nombre saneado al subirlo. Uno con letras fuera de ASCII va además codificado (RFC 6266),
     * que es lo que los navegadores leen; uno en ASCII va tal cual.
     */
    private static String disposicion(String nombre) {
        boolean ascii = nombre.chars().allMatch(c -> c >= 0x20 && c < 0x7f);

        return (ascii
                ? ContentDisposition.inline().filename(nombre)
                : ContentDisposition.inline().filename(nombre, StandardCharsets.UTF_8))
                .build().toString();
    }

    /** El {@code sub} del token como persona, o nulo si no lo es: nunca un identificador del cuerpo. */
    private static UUID sesion(Authentication autenticacion) {
        String sub = autenticacion instanceof JwtAuthenticationToken token
                ? token.getToken().getSubject()
                : autenticacion == null ? null : autenticacion.getName();
        try {
            return sub == null ? null : UUID.fromString(sub);
        } catch (IllegalArgumentException noEsUnaPersona) {
            return null;
        }
    }
}
