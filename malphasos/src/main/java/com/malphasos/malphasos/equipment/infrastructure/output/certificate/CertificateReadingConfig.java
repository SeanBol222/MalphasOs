package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificateReadingPolicy;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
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
 *
 * <p><b>Un valor vacío vale lo que el de siempre.</b> Los compose pasan las variables opcionales con {@code ${VAR:-}},
 * y una variable vacía no cae en el valor por defecto del {@code application.yaml}: llega como texto vacío. Por eso se
 * leen como texto y el vacío se cambia aquí por el valor de siempre.
 */
@Slf4j
@Configuration
public class CertificateReadingConfig {

    static final String MODELO = "claude-opus-5-5";
    static final int SEGUNDOS = 120;
    static final int MAXIMO_POR_HORA = 30;
    static final int MEMORIA_DE_LA_REVISION_MB = 256;
    static final int MINIMO_DE_MEMORIA_DE_LA_REVISION_MB = 64;
    static final int SEGUNDOS_DE_LA_REVISION = 20;

    @Bean
    public CertificateReaderPort certificateReader(
            @Value("${app.certificate-reading.api-key:}") String apiKey,
            @Value("${app.certificate-reading.model:}") String modelo,
            @Value("${app.certificate-reading.timeout-seconds:}") String segundos,
            @Value("${app.certificate-reading.base-url:}") String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            log.info("Lectura de certificados con IA: sin clave, no se lee ningún certificado");
            return new UnavailableCertificateReader();
        }

        String elModelo = modelo == null || modelo.isBlank() ? MODELO : modelo.strip();
        int espera = entero(segundos, SEGUNDOS, "timeout-seconds");
        log.info("Lectura de certificados con IA: activa, con el modelo {} y {} s de espera", elModelo, espera);
        return new ClaudeCertificateReaderAdapter(apiKey.strip(), elModelo, Duration.ofSeconds(espera), baseUrl);
    }

    @Bean
    public CertificateReadingPolicy certificateReadingPolicy(
            @Value("${app.certificate-reading.max-per-hour:}") String maximoPorHora) {
        return new CertificateReadingPolicy(entero(maximoPorHora, MAXIMO_POR_HORA, "max-per-hour"));
    }

    /**
     * Quién abre el PDF de un certificado: un proceso aparte, con su tope de memoria y de tiempo, nunca la aplicación
     * ({@link IsolatedCertificateInspector}).
     */
    @Bean
    public CertificatePdfPort certificatePdfPort(
            @Value("${app.certificate-reading.inspection-heap-mb:}") String memoriaMb,
            @Value("${app.certificate-reading.inspection-timeout-seconds:}") String segundos) {
        int memoria = entero(memoriaMb, MEMORIA_DE_LA_REVISION_MB, "inspection-heap-mb");
        if (memoria < MINIMO_DE_MEMORIA_DE_LA_REVISION_MB) {
            throw new IllegalArgumentException("app.certificate-reading.inspection-heap-mb es al menos "
                    + MINIMO_DE_MEMORIA_DE_LA_REVISION_MB);
        }
        return new IsolatedCertificateInspector(memoria,
                Duration.ofSeconds(entero(segundos, SEGUNDOS_DE_LA_REVISION, "inspection-timeout-seconds")));
    }

    /** Vacío, el de siempre; algo que no es un entero positivo, un error al arrancar y no una sorpresa al leer. */
    static int entero(String valor, int porDefecto, String nombre) {
        if (valor == null || valor.isBlank()) {
            return porDefecto;
        }
        try {
            int numero = Integer.parseInt(valor.strip());
            if (numero < 1) {
                throw new IllegalArgumentException("app.certificate-reading." + nombre + " es al menos 1");
            }
            return numero;
        } catch (NumberFormatException noEsUnEntero) {
            throw new IllegalArgumentException("app.certificate-reading." + nombre + " es un entero: " + valor);
        }
    }
}
