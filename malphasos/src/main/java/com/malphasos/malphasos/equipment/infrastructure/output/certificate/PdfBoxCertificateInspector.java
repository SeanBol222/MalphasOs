package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.io.IOException;
import java.util.concurrent.Semaphore;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Component;

/**
 * Abre el PDF con PDFBox para contar sus páginas y saber que se puede leer (V77, R2).
 *
 * <p><b>Las páginas se cuentan recorriéndolas</b>, no por el {@code /Count} que el archivo declara, que puede mentir; y
 * se deja de contar pasado el tope, porque basta saber que lo pasa. <b>Y se abre un PDF a la vez</b>: es la primera vez
 * que el sistema abre con PDFBox bytes que no generó él, sin un tope de memoria por documento, y dos de 20 MB a la vez
 * no deben poder sumar.
 */
@Component
public class PdfBoxCertificateInspector implements CertificatePdfPort {

    private final Semaphore unoALaVez = new Semaphore(1, true);

    @Override
    public int countPages(byte[] pdf) {
        unoALaVez.acquireUninterruptibly();
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            if (documento.isEncrypted()) {
                throw new CertificatePdfInvalidException("está cifrado");
            }

            int paginas = 0;
            for (PDPage ignorada : documento.getPages()) {
                paginas++;
                if (paginas > CertificateFile.MAXIMO_PAGINAS) {
                    break;
                }
            }
            if (paginas < 1) {
                // PDFBox es tolerante: un archivo roto que empieza como un PDF puede abrir sin ninguna página.
                throw new CertificatePdfInvalidException("no tiene páginas");
            }

            return paginas;
        } catch (InvalidPasswordException cifrado) {
            throw new CertificatePdfInvalidException("está cifrado");
        } catch (CertificatePdfInvalidException propio) {
            throw propio;
        } catch (IOException | RuntimeException roto) {
            throw new CertificatePdfInvalidException("no se puede abrir");
        } finally {
            unoALaVez.release();
        }
    }
}
