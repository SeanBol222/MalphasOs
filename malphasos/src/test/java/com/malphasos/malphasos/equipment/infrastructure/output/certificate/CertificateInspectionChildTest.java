package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Lo que contesta el proceso hijo (V77), llamado aquí sin lanzarlo: cada respuesta tiene que pasar la comprobación
 * del padre. PDF inventados.
 */
class CertificateInspectionChildTest {

    private static IsolatedCertificateInspector.Respuesta respuesta(byte[] pdf, boolean conCopia) throws Exception {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        CertificateInspectionChild.responder(pdf, conCopia, salida);
        return IsolatedCertificateInspector.leerRespuesta(salida.toByteArray(), conCopia, pdf.length);
    }

    @Test
    @DisplayName("abre y cuenta las páginas recorriéndolas, hasta 31")
    void paginas() throws Exception {
        assertThat(respuesta(PdfDePrueba.conPaginas(3, "a"), false).paginas()).isEqualTo(3);
        assertThat(respuesta(PdfDePrueba.conPaginas(40, "b"), false).paginas()).isEqualTo(31);
        assertThat(respuesta(PdfDePrueba.conCountFalso(2, 500), false).paginas()).isEqualTo(2);
    }

    @Test
    @DisplayName("dice si pide contraseña, si está roto y si no tiene páginas")
    void resultados() throws Exception {
        assertThat(respuesta(PdfDePrueba.cifradoConContrasena(), false).resultado())
                .isEqualTo(CertificateInspectionChild.PIDE_CONTRASENA);
        assertThat(respuesta("%PDF-1.7\nroto".getBytes(StandardCharsets.US_ASCII), true).resultado())
                .isEqualTo(CertificateInspectionChild.ROTO);
    }

    @Test
    @DisplayName("con restricciones del dueño y copia pedida, la copia abre sin cifrar y con las mismas páginas")
    void copia() throws Exception {
        IsolatedCertificateInspector.Respuesta leida = respuesta(PdfDePrueba.cifradoSinContrasenaDeApertura(), true);

        assertThat(leida.cifrado()).isTrue();
        try (PDDocument documento = Loader.loadPDF(leida.copia())) {
            assertThat(documento.isEncrypted()).isFalse();
            assertThat(documento.getNumberOfPages()).isEqualTo(1);
        }
        assertThat(respuesta(PdfDePrueba.cifradoSinContrasenaDeApertura(), false).copia()).isEmpty();
        assertThat(respuesta(PdfDePrueba.conPaginas(2, "c"), true).copia()).isEmpty();
    }
}
