package com.malphasos.malphasos.shared.domain.numeric;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Un número con una escala desorbitada no llega a ninguna cuenta: {@code 1e-100000000} y {@code 1e100000000} son
 * dos peticiones de pocos caracteres que, normalizadas, tardan minutos. Cada normalizador lo rechaza antes de tocarlo,
 * y cada prueba lo exige con un tope de tiempo: sin la guarda no falla por el mensaje, falla por el reloj.
 */
class SaneDecimalTest {

    private static final BigDecimal DIMINUTO = new BigDecimal("1e-100000000");
    private static final BigDecimal ENORME = new BigDecimal("1e100000000");
    private static final Duration TOPE = Duration.ofSeconds(3);

    private static void rechazaRapido(Executable accion) {
        assertTimeoutPreemptively(TOPE, () -> assertThatIllegalArgumentException().isThrownBy(accion::execute));
    }

    @Nested
    @DisplayName("El limite de la escala")
    class Limite {

        @Test
        @DisplayName("hasta 18 decimales, o un exponente de 18, pasa tal cual")
        void pasa() {
            BigDecimal decimales = new BigDecimal("0.123456789012345678");
            BigDecimal potencia = new BigDecimal("1E+18");

            assertThat(SaneDecimal.require(decimales, "x")).isSameAs(decimales);
            assertThat(SaneDecimal.require(potencia, "x")).isSameAs(potencia);
            assertThat(SaneDecimal.require(null, "x")).isNull();
        }

        @Test
        @DisplayName("19 decimales, o un exponente de 19, se rechazan")
        void seRechaza() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> SaneDecimal.require(new BigDecimal("0.1234567890123456789"), "una lectura"))
                    .withMessage("Un número tiene una escala fuera de lo razonable (una lectura): no se admiten más de"
                            + " 18 decimales ni un exponente mayor que 18");
            assertThatIllegalArgumentException().isThrownBy(() -> SaneDecimal.require(new BigDecimal("1E+19"), "x"));
            assertThatIllegalArgumentException().isThrownBy(() -> SaneDecimal.require(DIMINUTO, "x"));
            assertThatIllegalArgumentException().isThrownBy(() -> SaneDecimal.require(ENORME, "x"));
        }
    }

    @Nested
    @DisplayName("Cada normalizador lo rechaza antes de hacer cuentas")
    class Normalizadores {

        @Test
        @DisplayName("las condiciones ambientales")
        void condiciones() {
            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> new AmbientConditions(valor, null, null, null, null));
                rechazaRapido(() -> new AmbientConditions(null, null, null, null, valor));
            }
        }

        @Test
        @DisplayName("una lectura de calibracion y la resolucion del equipo")
        void lecturasYResolucion() {
            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> new PointReading(1, valor));
                rechazaRapido(() -> new ParameterRecord(UUID.randomUUID(), UUID.randomUUID(), valor, List.of(), List.of()));
            }
        }

        @Test
        @DisplayName("una lectura de verificacion")
        void lecturaDeVerificacion() {
            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> VerificationReading.of(UUID.randomUUID(), UUID.randomUUID(), 1, valor, BigDecimal.ONE));
                rechazaRapido(() -> VerificationReading.of(UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, valor));
            }
        }

        @Test
        @DisplayName("el valor y la tolerancia de una verificacion del tipo")
        void verificacionDelTipo() {
            Magnitude magnitud = new Magnitude(UUID.randomUUID(), "presion", "Presion", true);
            MeasurementUnit unidad = new MeasurementUnit(UUID.randomUUID(), magnitud.id(), "mmHg", "milimetro", true);

            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> VerificationPoint.of(1, valor));
                rechazaRapido(() -> TypeVerification.of(magnitud, unidad, VerificationMode.PATRON_CONSTANTE,
                        List.of(VerificationPoint.of(1, BigDecimal.TEN)), valor));
            }
        }

        @Test
        @DisplayName("la ficha tecnica del modelo")
        void fichaTecnica() {
            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> TechnicalSheet.of(null, null, null, valor, null, null, null, null, null));
                rechazaRapido(() -> TechnicalSheet.of(null, null, null, null, null, valor, null, null, null));
            }
        }

        @Test
        @DisplayName("la incertidumbre y el factor k de un patron")
        void incertidumbreDeUnPatron() {
            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                ReferenceStandard patron = ReferenceStandard.create("Patron", "Fluke", "S-1", "CAL-1",
                        LocalDate.of(2027, 1, 1), ReferenceStandardSheet.VACIA);
                rechazaRapido(() -> patron.declareUncertainties(
                        List.of(new StandardUncertainty(UUID.randomUUID(), valor, BigDecimal.TWO))));
                rechazaRapido(() -> patron.declareUncertainties(
                        List.of(new StandardUncertainty(UUID.randomUUID(), BigDecimal.ONE, valor))));
            }
        }

        @Test
        @DisplayName("el valor, el EMP y la carga de la plantilla de calibracion")
        void plantilla() {
            UUID unidad = UUID.randomUUID();

            for (BigDecimal valor : List.of(DIMINUTO, ENORME)) {
                rechazaRapido(() -> CalibrationTemplate.create("Termometro", CalibrationFamily.TERMOMETRIA, "Metodo", List.of(
                        new ParameterDraft(null, "Temperatura", unidad, false, List.of(new TestDraft(
                                CalibrationShape.EXACTITUD, null, null,
                                List.of(new PointDraft(valor, null, BigDecimal.ONE, false))))))));
                rechazaRapido(() -> CalibrationTemplate.create("Termometro", CalibrationFamily.TERMOMETRIA, "Metodo", List.of(
                        new ParameterDraft(null, "Temperatura", unidad, false, List.of(new TestDraft(
                                CalibrationShape.EXACTITUD, null, null,
                                List.of(new PointDraft(BigDecimal.TEN, null, valor, false))))))));
                rechazaRapido(() -> CalibrationTemplate.create("Balanza", CalibrationFamily.BALANZAS, "Metodo", List.of(
                        new ParameterDraft(null, "Masa", unidad, false, List.of(new TestDraft(
                                CalibrationShape.POSICIONES, null, valor,
                                List.of(new PointDraft(null, "Centro", BigDecimal.ONE, false))))))));
            }
        }
    }
}
