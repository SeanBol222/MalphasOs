package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Una de las cosas que se verifican en un tipo de equipo.
 *
 * <p>Un termohigrómetro manda <b>dos</b>: temperatura en °C y humedad relativa en %HR, cada una con su
 * modalidad y sus puntos. Hasta el 2026-10-03 solo cabía una por tipo.
 *
 * <p><b>Sin {@code cantidadDatos} desde el 2026-12-14</b> ({@code V74}, decidido por el usuario): decía
 * cuántas lecturas se tomaban en cada punto, y en cada punto se toma una. Los puntos van <b>en orden</b> y
 * un valor puede repetirse —85, 95, 98, 98 %SpO2—. Una petición antigua que lo mande no falla: la
 * propiedad desconocida se ignora.
 *
 * <p>La magnitud y la unidad llegan por identificador, y se eligen del catálogo que expone
 * {@code /v1/api/magnitudes}. La unidad tiene que ser <b>de esa</b> magnitud: si no, la respuesta es un
 * 409 con código propio, porque los dos identificadores son correctos y lo que falla es la combinación.
 */
@Schema(name = "TypeVerificationRequest")
public record TypeVerificationRequest(
        @NotNull(message = "La verificacion necesita saber que magnitud mide")
        @Schema(description = "Que se mide. Del catalogo de magnitudes")
        UUID magnitudId,

        @NotNull(message = "La verificacion necesita su unidad")
        @Schema(description = "En que unidad. Tiene que ser una unidad de esa magnitud")
        UUID unidadId,

        @NotNull(message = "La verificacion necesita su modalidad")
        @Schema(description = "Como se verifica esta magnitud en este tipo de equipo")
        VerificationMode modalidad,

        @Valid
        @Schema(description = "Valores constantes en los que se verifica, EN ORDEN: es el orden en que se"
                + " recorren y en cada uno se toma una lectura. Un valor puede repetirse (V74). Al menos uno"
                + " con modalidad constante; vacio o ausente con patron y equipo variables. Como mucho 100")
        @Size(max = TypeVerification.MAXIMO_PUNTOS, message = "Una verificacion admite como mucho 100 puntos")
        List<VerificationPointRequest> puntos,

        @Positive(message = "La tolerancia tiene que ser mayor que cero")
        @Digits(integer = 8, fraction = 4, message = "La tolerancia admite como mucho 4 decimales")
        @Schema(description = "Error admitido, en la unidad de la verificacion. Opcional: sin ella no se"
                + " dice si una lectura es conforme", example = "0.5")
        BigDecimal tolerancia) {

    /** Sin tolerancia: la forma de antes de V26. */
    public TypeVerificationRequest(
            UUID magnitudId,
            UUID unidadId,
            VerificationMode modalidad,
            List<VerificationPointRequest> puntos) {
        this(magnitudId, unidadId, modalidad, puntos, null);
    }
}
