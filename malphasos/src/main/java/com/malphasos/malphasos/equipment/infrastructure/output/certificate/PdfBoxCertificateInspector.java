package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Component;

/**
 * Abre el PDF con PDFBox para contar sus páginas y saber que no está cifrado (V77, R2). Un PDF cifrado con contraseña
 * de apertura no abre; uno que abre sin ella pero trae restricciones también se rechaza: la IA no lo leería igual y
 * una persona no podría copiar de él.
 */
@Component
public class PdfBoxCertificateInspector implements CertificatePdfPort {

    @Override
    public int countPages(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            if (documento.isEncrypted()) {
                throw new CertificatePdfInvalidException("esta cifrado");
            }

            int paginas = documento.getNumberOfPages();
            if (paginas < 1) {
                // PDFBox es tolerante: un archivo roto que empieza como un PDF puede abrir sin ninguna página.
                throw new CertificatePdfInvalidException("no tiene paginas");
            }

            return paginas;
        } catch (InvalidPasswordException cifrado) {
            throw new CertificatePdfInvalidException("esta cifrado");
        } catch (IOException | RuntimeException roto) {
            if (roto instanceof CertificatePdfInvalidException propio) {
                throw propio;
            }
            throw new CertificatePdfInvalidException("no se puede abrir");
        }
    }
}
