package com.malphasos.malphasos.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;

/**
 * Que dos secciones de calibración dicen lo mismo, para las pruebas que la escriben y la vuelven a leer
 * (2026-12-18): las mismas condiciones y, por parámetro, lo que {@link ParameterRecord#diceLoMismoQue} compara,
 * sin contar el orden en que vuelven los parámetros ni los puntos.
 *
 * <p>Era {@code CalibrationRecord.diceLoMismoQue}, que ningún código de producción llamaba: el agregado compara
 * parámetro a parámetro. Se quitó con el resto del código sin uso (D19) y la comparación se quedó aquí, que es
 * donde se usaba.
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
