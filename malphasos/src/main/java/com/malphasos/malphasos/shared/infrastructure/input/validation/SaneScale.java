package com.malphasos.malphasos.shared.infrastructure.input.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Un número con una escala razonable: ni más de 18 decimales ni un exponente mayor que 18. Rechaza en la puerta, antes
 * de que ningún servicio haga una cuenta, lo que {@code com.malphasos.malphasos.shared.domain.numeric.SaneDecimal}
 * rechaza en el dominio: {@code 1e-100000000} es una petición pequeña que, normalizada, ocupa un hilo minutos.
 *
 * <p>No dice cuántos decimales caben en un campo —eso es de {@code @Digits} o del dominio— ni cambia lo que ya se
 * aceptaba: lo que pase de seis decimales sigue redondeándose donde se redondeaba. Nulo es válido; que falte lo dice
 * {@code @NotNull}.
 */
@Documented
@Constraint(validatedBy = SaneScaleValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface SaneScale {

    String message() default "El numero tiene una escala fuera de lo razonable: no se admiten mas de 18 decimales";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
