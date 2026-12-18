package com.malphasos.malphasos.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;

/**
 * Que dos secciones de calibración dicen lo mismo, para las pruebas que la escriben y la vuelven a leer: las mismas
 * condiciones y, por parámetro, lo que {@link ParameterRecord#diceLoMismoQue} compara, sin contar el orden en que
 * vuelven los parámetros ni los puntos.
 */
public final class MismaCalibracion {

    private MismaCalibracion() {
    }

    public static void assertDiceLoMismo(CalibrationRecord leida, CalibrationRecord esperada) {
        assertThat(leida.condiciones()).isEqualTo(esperada.condiciones());
        assertThat(leida.parametros()).hasSameSizeAs(esperada.parametros());
        for (ParameterRecord parametro : esperada.parametros()) {
            assertThat(leida.parametro(parametro.idParametro()))
                    .describedAs("El parámetro %s", parametro.idParametro())
                    .hasValueSatisfying(leido -> assertThat(leido.diceLoMismoQue(parametro)).isTrue());
        }
    }
}
