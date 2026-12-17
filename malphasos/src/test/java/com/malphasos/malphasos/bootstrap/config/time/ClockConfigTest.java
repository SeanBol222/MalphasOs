package com.malphasos.malphasos.bootstrap.config.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El reloj de la aplicación marca la hora de la empresa, la de {@code app.time-zone}, y no la del servidor, que en
 * producción es UTC: una firma a las diez de la noche se imprimía con la fecha del día siguiente (2026-12-10). Ronda
 * completa antes de la versión (2026-12-16): ninguna prueba fijaba la zona del bean.
 */
@DisplayName("ClockConfig: el reloj en la zona de la empresa")
class ClockConfigTest {

    @Test
    @DisplayName("el reloj lleva la zona configurada, aunque el servidor este en otra")
    void enLaZonaDeLaEmpresa() {
        assertThat(new ClockConfig().reloj("America/Bogota").getZone()).isEqualTo(ZoneId.of("America/Bogota"));
        assertThat(new ClockConfig().reloj("Europe/Madrid").getZone()).isEqualTo(ZoneId.of("Europe/Madrid"));
    }
}
