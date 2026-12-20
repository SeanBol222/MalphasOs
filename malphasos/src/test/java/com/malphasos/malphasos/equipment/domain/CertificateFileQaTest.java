package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La huella y el nombre de un archivo de certificado (V77) en lo que la segunda ronda completa encontró sin prueba
 * (QA, 2026-12-20): una huella es exactamente 64 cifras, nula no es huella, y el nombre que se guarda tiene hasta 200
 * caracteres aunque no pase por el saneado.
 */
class CertificateFileQaTest {

    private static final String HUELLA = "e".repeat(64);

    @Test
    @DisplayName("una huella con algo más detrás de las 64 cifras no es una huella")
    void huellaExacta() {
        assertThat(CertificateFile.esHuella(HUELLA)).isTrue();
        assertThat(CertificateFile.esHuella(HUELLA + "0")).isFalse();
        assertThat(CertificateFile.esHuella(HUELLA + "/x")).isFalse();
    }

    @Test
    @DisplayName("nula no es una huella, y no se acepta")
    void huellaNula() {
        assertThat(CertificateFile.esHuella(null)).isFalse();
        assertThatThrownBy(() -> CertificateFile.requireHuella(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un nombre de más de 200 caracteres no se guarda, aunque no haya pasado por el saneado")
    void nombreLargo() {
        assertThatThrownBy(() -> new CertificateFile(HUELLA, "n".repeat(201), 1, 10, Instant.now(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new CertificateFile(HUELLA, "n".repeat(200), 1, 10, Instant.now(), null).nombre()).hasSize(200);
    }
}
