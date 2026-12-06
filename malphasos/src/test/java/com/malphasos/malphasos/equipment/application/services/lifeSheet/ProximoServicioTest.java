package com.malphasos.malphasos.equipment.application.services.lifeSheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.externalIntervention.ExternalServiceType;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionResult;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionType;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El próximo servicio de la hoja de vida (2026-12-05, decidido por el usuario): el último preventivo más la
 * periodicidad de su orden, con la regla del informe.
 */
class ProximoServicioTest {

    @Test
    @DisplayName("cuenta el último preventivo, aunque después haya un correctivo o una calibración")
    void elUltimoPreventivo() {
        LocalDate proximo = new UnaHojaDeVida()
                .con(InterventionType.CORRECTIVO, null, LocalDate.of(2026, 11, 20))
                .con(InterventionType.CALIBRACION, "ANUAL", LocalDate.of(2026, 10, 5))
                .con(InterventionType.PREVENTIVO, "TRIMESTRAL", LocalDate.of(2026, 9, 15))
                .con(InterventionType.PREVENTIVO, "MENSUAL", LocalDate.of(2026, 3, 1))
                .hoja().proximoServicio();

        assertThat(proximo).isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    @DisplayName("el orden en que llegan no importa: manda la fecha")
    void mandaLaFecha() {
        LocalDate proximo = new UnaHojaDeVida()
                .con(InterventionType.PREVENTIVO, "MENSUAL", LocalDate.of(2026, 3, 1))
                .con(InterventionType.PREVENTIVO, "SEMESTRAL", LocalDate.of(2026, 8, 31))
                .hoja().proximoServicio();

        // El 31 de agosto más seis meses es el último día de febrero, como en el informe.
        assertThat(proximo).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    @DisplayName("un preventivo de otra empresa no cuenta: no tiene orden ni periodicidad")
    void laExternaNoCuenta() {
        LocalDate proximo = new UnaHojaDeVida()
                .conExterna(ExternalServiceType.PREVENTIVO, InterventionResult.OPERATIVO, LocalDate.of(2026, 11, 1))
                .con(InterventionType.PREVENTIVO, "ANUAL", LocalDate.of(2026, 1, 10))
                .hoja().proximoServicio();

        assertThat(proximo).isEqualTo(LocalDate.of(2027, 1, 10));
    }

    @Test
    @DisplayName("sin preventivos, o con la orden del último sin periodicidad, no hay próximo")
    void sinDato() {
        assertThat(new UnaHojaDeVida().hoja().proximoServicio()).isNull();
        assertThat(new UnaHojaDeVida()
                .con(InterventionType.CORRECTIVO, "MENSUAL", LocalDate.of(2026, 11, 20))
                .hoja().proximoServicio()).isNull();
        assertThat(new UnaHojaDeVida()
                .con(InterventionType.PREVENTIVO, null, LocalDate.of(2026, 11, 20))
                .con(InterventionType.PREVENTIVO, "MENSUAL", LocalDate.of(2026, 1, 20))
                .hoja().proximoServicio()).isNull();
    }
}
