package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.PdfBoxCertificateInspector;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Abrir el PDF de un certificado (V77, R2): páginas, cifrado y roto, con PDF inventados. */
class PdfBoxCertificateInspectorTest {

    private final PdfBoxCertificateInspector inspector = new PdfBoxCertificateInspector();

    @Test
    @DisplayName("cuenta las páginas")
    void cuentaLasPaginas() {
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(1, "a"))).isEqualTo(1);
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(31, "b"))).isEqualTo(31);
    }

    @Test
    @DisplayName("uno que pide contraseña está cifrado")
    void conContrasena() {
        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoConContrasena()))
                .isInstanceOf(CertificatePdfInvalidException.class)
                .hasMessageContaining("cifrado");
    }

    @Test
    @DisplayName("uno que abre sin contraseña pero con restricciones también está cifrado")
    void conRestricciones() {
        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoSinContrasenaDeApertura()))
                .isInstanceOf(CertificatePdfInvalidException.class)
                .hasMessageContaining("cifrado");
    }

    @Test
    @DisplayName("uno que empieza como PDF y está roto no se abre")
    void roto() {
        assertThatThrownBy(() -> inspector.countPages("%PDF-1.7\nesto no es un pdf".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }
}
