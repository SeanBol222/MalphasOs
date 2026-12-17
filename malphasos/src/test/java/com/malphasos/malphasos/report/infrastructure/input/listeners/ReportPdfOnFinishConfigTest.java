package com.malphasos.malphasos.report.infrastructure.input.listeners;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;

/**
 * La configuración con que se despliega: el PDF de un informe se guarda al cerrarlo (2026-12-05), y las conversiones
 * van de una en una, como pide un servidor de dos vCPU. Las pruebas apagan el oyente en su propio perfil; esto mira
 * el {@code application.yaml} que se despliega. Ronda completa antes de la versión (2026-12-16).
 */
@DisplayName("El application.yaml que se despliega: el PDF al cerrar")
class ReportPdfOnFinishConfigTest {

    @Test
    @DisplayName("el PDF se genera al cerrar y con una conversion a la vez, salvo que el entorno diga otra cosa")
    void seGeneraAlCerrar() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        // Por su ruta y no por el classpath: en las pruebas el application.yaml de pruebas sombrea al principal.
        yaml.setResources(new FileSystemResource("src/main/resources/application.yaml"));
        Properties propiedades = yaml.getObject();

        assertThat(propiedades.getProperty("app.pdf.generate-on-finish")).isEqualTo("true");
        assertThat(propiedades.getProperty("app.pdf.parallel-conversions")).isEqualTo("${APP_PDF_PARALLEL_CONVERSIONS:1}");
    }
}
