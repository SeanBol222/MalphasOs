package com.malphasos.malphasos.shared.infrastructure.input.validation;

import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;

/** Ver {@link SaneScale}: la misma regla del dominio, en la puerta. */
public class SaneScaleValidator implements ConstraintValidator<SaneScale, BigDecimal> {

    @Override
    public boolean isValid(BigDecimal valor, ConstraintValidatorContext contexto) {
        return valor == null
                || (valor.scale() <= SaneDecimal.ESCALA_MAXIMA && valor.scale() >= -SaneDecimal.ESCALA_MAXIMA);
    }
}
