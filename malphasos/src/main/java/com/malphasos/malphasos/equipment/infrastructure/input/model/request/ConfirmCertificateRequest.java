package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lo que una persona confirmó de un certificado contra su PDF (V77). Mismo número que el vigente, comparado sin
 * espacios en los extremos: completa. Otro número: renueva, y el vigente pasa a los anteriores.
 */
@Schema(name = "ConfirmCertificateRequest")
public record ConfirmCertificateRequest(
        @Schema(description = "La lectura que se confirma: la que devolvió la subida")
        @NotNull(message = "La lectura es obligatoria")
        UUID idLectura,
        @NotBlank(message = "El certificado es obligatorio")
        @Size(max = 80, message = "El certificado no puede pasar de 80 caracteres")
        String certificado,
        @Schema(types = {"string", "null"})
        @Size(max = 120, message = "La empresa calibradora no puede pasar de 120 caracteres")
        String empresaCalibradora,
        @Schema(description = "No posterior al vencimiento", types = {"string", "null"})
        LocalDate fechaCalibracion,
        @NotNull(message = "El vencimiento del certificado es obligatorio")
        LocalDate vencimientoCertificado,
        @Schema(types = {"string", "null"})
        @Size(max = 120, message = "El rango no puede pasar de 120 caracteres")
        String rango,
        @Schema(types = {"string", "null"})
        @Size(max = 80, message = "La resolución no puede pasar de 80 caracteres")
        String resolucion,
        @Schema(description = "Las del certificado, una por unidad: lo que se envia es lo que queda. Puede ir vacia,"
                + " no faltar")
        @NotNull(message = "La lista de incertidumbres es obligatoria, aunque esté vacía")
        @Size(max = 50, message = "Un certificado declara como mucho 50 incertidumbres")
        List<@NotNull(message = "Cada incertidumbre necesita sus datos") @Valid UncertaintyRequest> incertidumbres,
        @Schema(description = "Obligatorio en true cuando la serie leida no coincide con la del patron")
        @NotNull(message = "Hay que decir si se comparó la serie")
        Boolean serieConfirmada) {

    @Schema(name = "ConfirmedUncertaintyRequest")
    public record UncertaintyRequest(
            @NotNull(message = "La incertidumbre necesita su unidad") UUID idUnidad,
            @Schema(description = "La U expandida, mayor que cero")
            @NotNull(message = "La incertidumbre necesita su valor") BigDecimal incertidumbre,
            @Schema(description = "El factor de cobertura k, desde 1")
            @NotNull(message = "La incertidumbre necesita su factor de cobertura") BigDecimal factorCobertura) {
    }

    public List<StandardUncertainty> toUncertainties() {
        return incertidumbres.stream()
                .map(u -> new StandardUncertainty(u.idUnidad(), u.incertidumbre(), u.factorCobertura()))
                .toList();
    }
}
