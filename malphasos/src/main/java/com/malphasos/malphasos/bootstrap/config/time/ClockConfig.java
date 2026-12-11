package com.malphasos.malphasos.bootstrap.config.time;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El reloj de la aplicación: el día es el de la zona de la empresa ({@code app.time-zone}, Bogotá por omisión) y no
 * el del servidor, que en un contenedor es UTC y a las siete de la noche ya está en mañana.
 *
 * <p>Lo usan los servicios que deciden con el día —la vigencia de un certificado, el día en que se copia un
 * patrón—; los más viejos se construyen su propio reloj con la misma propiedad y por eso siguen igual.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock reloj(@Value("${app.time-zone:America/Bogota}") String zona) {
        return Clock.system(ZoneId.of(zona));
    }
}
