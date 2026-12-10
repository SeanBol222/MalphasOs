package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Las incertidumbres que declara el certificado vigente de un equipo patrón (V70): la lista entera, una por
 * unidad. Vacía, las quita todas.
 */
@Schema(name = "DeclareStandardUncertaintiesRequest")
public record DeclareStandardUncertaintiesRequest(
        @NotNull(message = "La lista de incertidumbres es obligatoria, aunque esté vacía")
        @Size(max = 50, message = "Un certificado declara como mucho 50 incertidumbres")
        List<@NotNull(message = "Cada incertidumbre necesita sus datos") @Valid UncertaintyRequest> incertidumbres) {

    private static final BigDecimal FACTOR_USUAL = new BigDecimal("2");

    @Schema(name = "StandardUncertaintyRequest")
    public record UncertaintyRequest(
            @NotNull(message = "La incertidumbre necesita su unidad") UUID idUnidad,
            @Schema(description = "La U expandida del certificado, mayor que cero, en la unidad que se declara")
            @NotNull(message = "La incertidumbre necesita su valor") BigDecimal incertidumbre,
            @Schema(description = "El factor de cobertura k del certificado, desde 1. Si no va, 2, que es lo usual")
            BigDecimal factorCobertura) {
    }

    public List<StandardUncertainty> toUncertainties() {
        return incertidumbres.stream()
                .map(incertidumbre -> new StandardUncertainty(
                        incertidumbre.idUnidad(), incertidumbre.incertidumbre(),
                        incertidumbre.factorCobertura() == null ? FACTOR_USUAL : incertidumbre.factorCobertura()))
                .toList();
    }
}
