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
    @DisplayName("uno que pide contraseña para abrirse no sirve")
    void conContrasena() {
        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoConContrasena()))
                .isInstanceOf(CertificatePdfInvalidException.class)
                .hasMessageContaining("contraseña");
    }

    @Test
    @DisplayName("uno que abre sin contraseña pero con restricciones del dueño se acepta, con sus páginas")
    void conRestricciones() {
        assertThat(inspector.countPages(PdfDePrueba.cifradoSinContrasenaDeApertura())).isEqualTo(1);
    }

    @Test
    @DisplayName("para leerlo, uno con restricciones se copia sin ellas y con las mismas páginas")
    void sinRestriccionesParaLeer() throws Exception {
        byte[] original = PdfDePrueba.cifradoSinContrasenaDeApertura();

        byte[] copia = inspector.withoutRestrictions(original);

        assertThat(copia).isNotEqualTo(original);
        try (var documento = org.apache.pdfbox.Loader.loadPDF(copia)) {
            assertThat(documento.isEncrypted()).isFalse();
            assertThat(documento.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("uno sin restricciones se lee tal cual: la misma copia de bytes")
    void sinCifrarTalCual() {
        byte[] original = PdfDePrueba.conPaginas(2, "tal-cual");

        assertThat(inspector.withoutRestrictions(original)).isSameAs(original);
    }

    @Test
    @DisplayName("si la copia no se puede hacer, lo dice")
    void copiaImposible() {
        assertThatThrownBy(() -> inspector.withoutRestrictions(PdfDePrueba.cifradoConContrasena()))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("uno que empieza como PDF y está roto no se abre")
    void roto() {
        assertThatThrownBy(() -> inspector.countPages("%PDF-1.7\nesto no es un pdf".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("las páginas se cuentan recorriéndolas, no por el /Count que el archivo declara")
    void unCountQueMiente() {
        assertThat(inspector.countPages(PdfDePrueba.conCountFalso(31, 1))).isGreaterThan(30);
        assertThat(inspector.countPages(PdfDePrueba.conCountFalso(2, 500))).isEqualTo(2);
    }

    @Test
    @DisplayName("se deja de contar pasado el tope: basta saber que lo pasa")
    void seDetienePasadoElTope() {
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(40, "largo"))).isEqualTo(31);
    }

    @Test
    @DisplayName("abre un PDF a la vez: dos llamadas en paralelo terminan las dos")
    void unoALaVez() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(3, "paralelo");
        var hilos = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var futuros = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < 8; i++) {
                futuros.add(hilos.submit(() -> inspector.countPages(pdf)));
            }
            for (var futuro : futuros) {
                assertThat(futuro.get()).isEqualTo(3);
            }
            assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoConContrasena()))
                    .isInstanceOf(CertificatePdfInvalidException.class);
            // Un fallo devuelve el permiso: la siguiente sigue abriendo.
            assertThat(inspector.countPages(pdf)).isEqualTo(3);
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    @DisplayName("una bomba de descompresión en el flujo de las páginas no se abre: se rechaza en segundos")
    void bombaDeDescompresion() {
        byte[] bomba = PdfDePrueba.bombaDeDescompresion(512L * 1024 * 1024);
        long inicio = System.nanoTime();

        assertThatThrownBy(() -> inspector.countPages(bomba)).isInstanceOf(CertificatePdfInvalidException.class);
        assertThatThrownBy(() -> inspector.withoutRestrictions(bomba)).isInstanceOf(CertificatePdfInvalidException.class);
        assertThat((System.nanoTime() - inicio) / 1_000_000_000L).isLessThan(30);
        // Y el inspector sigue abriendo: el semáforo se devolvió.
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(2, "despues"))).isEqualTo(2);
    }

    @Test
    @DisplayName("un flujo de objetos que se infla poco, como el de un PDF normal, se abre")
    void flujoNormal() {
        byte[] pequena = PdfDePrueba.bombaDeDescompresion(1024 * 1024);

        assertThat(inspector.countPages(pequena)).isEqualTo(1);
    }

    @Test
    @DisplayName("los PDF que guarda PDFBox llevan flujos de objetos, y se miden sin rechazarlos")
    void pdfComprimido() {
        byte[] pdf = PdfDePrueba.conPaginas(30, "comprimido");

        assertThat(new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1)).contains("/ObjStm");
        assertThat(inspector.countPages(pdf)).isEqualTo(30);
    }
}
