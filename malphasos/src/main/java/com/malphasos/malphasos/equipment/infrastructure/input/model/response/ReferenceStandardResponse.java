package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Schema(name = "ReferenceStandardResponse")
public record ReferenceStandardResponse(
        UUID id,
        String nombre,
        String marca,
        String serie,
        String certificado,
        LocalDate vencimientoCertificado,
        String modelo,
        String codigoInterno,
        String rango,
        String resolucion,
        LocalDate fechaCalibracion,
        String empresaCalibradora,
        boolean estadoActivo,
        @Schema(description = "Lo que declara el certificado vigente, una por unidad (V70); vacía si no declara ninguna")
        List<UncertaintyResponse> incertidumbres) {

    @Schema(name = "StandardUncertaintyResponse")
    public record UncertaintyResponse(UUID idUnidad, BigDecimal incertidumbre, BigDecimal factorCobertura) {
    }

    public static ReferenceStandardResponse from(ReferenceStandard patron) {
        ReferenceStandardSheet ficha = patron.getFicha();
        return new ReferenceStandardResponse(patron.getId(), patron.getNombre(), patron.getMarca(),
                patron.getSerie(), patron.getCertificado(), patron.getVencimientoCertificado(), ficha.modelo(),
                ficha.codigoInterno(), ficha.rango(), ficha.resolucion(), ficha.fechaCalibracion(),
                ficha.empresaCalibradora(), patron.isEstadoActivo(),
                patron.getIncertidumbres().stream()
                        .sorted(Comparator.comparing(incertidumbre -> incertidumbre.idUnidad().toString()))
                        .map(incertidumbre -> new UncertaintyResponse(
                                incertidumbre.idUnidad(), sinCeros(incertidumbre.incertidumbre()),
                                sinCeros(incertidumbre.factorCobertura())))
                        .toList());
    }

    /** 0,500000 se lee 0.5 y 2,00 se lee 2: la escala de la base no es un dato. */
    private static BigDecimal sinCeros(BigDecimal valor) {
        BigDecimal limpio = valor.stripTrailingZeros();

        return limpio.scale() < 0 ? limpio.setScale(0) : limpio;
    }

    public static List<ReferenceStandardResponse> fromList(List<ReferenceStandard> patrones) {
        return patrones.stream().map(ReferenceStandardResponse::from).toList();
    }
}
