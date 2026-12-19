package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * El tope de la subida dicho con el código del certificado (V77): 413 {@code ERR_EQUIPMENT_033}. MockMvc no parte una
 * subida de verdad, así que el tope del servidor no se puede provocar aquí: se comprueba que, si llega al controlador,
 * el advice lo traduce, y que la subida se lee al resolver el argumento, que es lo que hace que llegue.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateUploadLimitTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private StandardCertificateServicePort servicio;

    @Test
    @DisplayName("el tope de la subida en esta ruta responde 413 ERR_EQUIPMENT_033")
    void elTopeConSuCodigo() throws Exception {
        when(servicio.upload(any())).thenThrow(new MaxUploadSizeExceededException(20971520));

        mockMvc.perform(multipart("/v1/api/reference-standards/" + UUID.randomUUID() + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", new byte[] {1}))
                        .param("leer", "false"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_033"));
    }

    /**
     * Se lee el {@code application.yaml} de producción del disco: el de las pruebas lo tapa en el classpath, de modo
     * que el entorno de esta prueba no dice lo que corre en el servidor.
     */
    @Test
    @DisplayName("en produccion la subida se lee al resolver el argumento, para que el tope llegue al advice")
    void laSubidaSeLeeTarde() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yaml"));
        Properties produccion = yaml.getObject();

        assertThat(produccion).isNotNull();
        assertThat(produccion.getProperty("spring.servlet.multipart.resolve-lazily")).isEqualTo("true");
        assertThat(produccion.getProperty("spring.servlet.multipart.max-file-size")).isEqualTo("20MB");
    }
}
