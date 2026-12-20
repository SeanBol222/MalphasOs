package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Los valores por defecto de la lectura de certificados con los que arranca una instalación (QA, segunda ronda
 * completa, 2026-12-20). Las pruebas corren con su propio {@code application.yaml}, que tapa el de producción: este
 * lee el de {@code src/main/resources} tal cual. Sin clave por defecto nada sale del servidor (D2, R1), y los topes
 * por defecto del código son los mismos que los del archivo.
 */
class CertificateReadingDefaultsQaTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> lecturaDeCertificados() throws Exception {
        try (InputStream entrada = Files.newInputStream(Path.of("src/main/resources/application.yaml"))) {
            Map<String, Object> raiz = new Yaml().load(entrada);
            Map<String, Object> app = (Map<String, Object>) raiz.get("app");
            return (Map<String, Object>) app.get("certificate-reading");
        }
    }

    @Test
    @DisplayName("sin variable de entorno no hay clave: la instalación no lee con IA")
    void sinClavePorDefecto() throws Exception {
        assertThat(lecturaDeCertificados().get("api-key")).isEqualTo("${ANTHROPIC_API_KEY:}");
    }

    @Test
    @DisplayName("los topes por defecto del archivo son los del diseño y los del código")
    void topesPorDefecto() throws Exception {
        Map<String, Object> lectura = lecturaDeCertificados();

        assertThat(lectura.get("max-per-hour")).isEqualTo("${APP_CERTIFICATE_READING_MAX_PER_HOUR:"
                + CertificateReadingConfig.MAXIMO_POR_HORA + "}");
        assertThat(lectura.get("timeout-seconds")).isEqualTo("${APP_CERTIFICATE_READING_TIMEOUT_SECONDS:"
                + CertificateReadingConfig.SEGUNDOS + "}");
        assertThat(lectura.get("inspection-heap-mb")).isEqualTo("${APP_CERTIFICATE_READING_INSPECTION_HEAP_MB:"
                + CertificateReadingConfig.MEMORIA_DE_LA_REVISION_MB + "}");
        assertThat(lectura.get("inspection-timeout-seconds"))
                .isEqualTo("${APP_CERTIFICATE_READING_INSPECTION_TIMEOUT_SECONDS:"
                        + CertificateReadingConfig.SEGUNDOS_DE_LA_REVISION + "}");
        assertThat(CertificateReadingConfig.MAXIMO_POR_HORA).isEqualTo(30);
        assertThat(CertificateReadingConfig.SEGUNDOS).isEqualTo(120);
        assertThat(CertificateReadingConfig.MEMORIA_DE_LA_REVISION_MB).isEqualTo(256);
        assertThat(CertificateReadingConfig.SEGUNDOS_DE_LA_REVISION).isEqualTo(20);
    }
}
