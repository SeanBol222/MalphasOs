package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificateReadingPolicy;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Quién lee los certificados (V77, D2, D13): con clave, la API de Claude; sin ella, nadie, y nada sale del servidor.
 * La clave viene de {@code ANTHROPIC_API_KEY}, en el {@code .env} de quien instala; no se escribe en ningún archivo del
 * repositorio ni en un registro: aquí solo se dice si la hay.
 */
@Slf4j
@Configuration
public class CertificateReadingConfig {

    @Bean
    public CertificateReaderPort certificateReader(
            @Value("${app.certificate-reading.api-key:}") String apiKey,
            @Value("${app.certificate-reading.model:claude-opus-5-5}") String modelo,
            @Value("${app.certificate-reading.timeout-seconds:120}") int segundos,
            @Value("${app.certificate-reading.base-url:}") String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            log.info("Lectura de certificados con IA: sin clave, no se lee ningún certificado");
            return new UnavailableCertificateReader();
        }

        log.info("Lectura de certificados con IA: activa, con el modelo {} y {} s de espera", modelo, segundos);
        return new ClaudeCertificateReaderAdapter(apiKey, modelo, Duration.ofSeconds(segundos), baseUrl);
    }

    @Bean
    public CertificateReadingPolicy certificateReadingPolicy(
            @Value("${app.certificate-reading.max-per-hour:30}") int maximoPorHora) {
        return new CertificateReadingPolicy(maximoPorHora);
    }
}
