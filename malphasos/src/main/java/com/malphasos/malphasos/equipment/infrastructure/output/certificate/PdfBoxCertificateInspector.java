package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.Semaphore;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Abre el PDF con PDFBox para contar sus páginas y saber que se puede leer (V77, R2).
 *
 * <p>Un PDF que se abre sin contraseña se acepta aunque lleve restricciones del dueño —impedir editarlo es lo usual en
 * los certificados de laboratorios acreditados— y se guarda tal como llegó. Solo uno que pide contraseña para abrirse
 * no sirve.
 *
 * <p><b>Las páginas se cuentan recorriéndolas</b>, no por el {@code /Count} que el archivo declara, que puede mentir; y
 * se deja de contar pasado el tope, porque basta saber que lo pasa. <b>Y se abre un PDF a la vez</b>: es la primera vez
 * que el sistema abre con PDFBox bytes que no generó él, sin un tope de memoria por documento, y dos de 20 MB a la vez
 * no deben poder sumar.
 *
 * <p><b>Y una bomba de descompresión no se abre</b> (QA, V77): antes de PDFBox se mide cuánto se inflan los flujos de
 * objetos ({@link ObjectStreamInflationBound}), y lo que aun así pida más memoria de la que hay se rechaza como un PDF
 * ilegible, dentro del semáforo, sin que la aplicación caiga.
 */
@Slf4j
@Component
public class PdfBoxCertificateInspector implements CertificatePdfPort {

    private final Semaphore unoALaVez = new Semaphore(1, true);

    @Override
    public int countPages(byte[] pdf) {
        unoALaVez.acquireUninterruptibly();
        try {
            return contar(pdf);
        } finally {
            unoALaVez.release();
        }
    }

    private int contar(byte[] pdf) {
        if (ObjectStreamInflationBound.excede(pdf, ObjectStreamInflationBound.MAXIMO_INFLADO)) {
            log.warn("Un PDF de certificado infla sus flujos de objetos por encima del tope: se rechaza como ilegible");
            throw new CertificatePdfInvalidException("no se puede abrir");
        }
        try (PDDocument documento = Loader.loadPDF(pdf)) {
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
            throw new CertificatePdfInvalidException("pide contraseña para abrirse");
        } catch (CertificatePdfInvalidException propio) {
            throw propio;
        } catch (IOException | RuntimeException roto) {
            throw new CertificatePdfInvalidException("no se puede abrir");
        } catch (OutOfMemoryError bomba) {
            throw sinMemoria();
        }
    }

    /** Sin cifrar, tal cual; con restricciones del dueño, una copia que no las lleva. */
    @Override
    public byte[] withoutRestrictions(byte[] pdf) {
        unoALaVez.acquireUninterruptibly();
        try {
            return copiaSinRestricciones(pdf);
        } finally {
            unoALaVez.release();
        }
    }

    private byte[] copiaSinRestricciones(byte[] pdf) {
        if (ObjectStreamInflationBound.excede(pdf, ObjectStreamInflationBound.MAXIMO_INFLADO)) {
            throw new CertificatePdfInvalidException("no se pudo preparar para leerlo");
        }
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            if (!documento.isEncrypted()) {
                return pdf;
            }

            documento.setAllSecurityToBeRemoved(true);
            ByteArrayOutputStream copia = new ByteArrayOutputStream(pdf.length);
            documento.save(copia);

            return copia.toByteArray();
        } catch (IOException | RuntimeException roto) {
            throw new CertificatePdfInvalidException("no se pudo preparar para leerlo");
        } catch (OutOfMemoryError bomba) {
            throw sinMemoria();
        }
    }

    /**
     * Un PDF que al abrirlo pide más memoria de la que hay —una bomba de descompresión: unos megas que se inflan a
     * gigas en el flujo de objetos donde viven las páginas— no se puede leer. PDFBox infla esos flujos enteros en
     * memoria y no respeta un tope de caché para ellos, así que el único punto de contención es aquí: dentro del
     * semáforo, con un solo PDF abriéndose a la vez, la memoria que no alcanzó es la de este PDF, y al soltarlo
     * vuelve. Una línea de registro, sin nada del archivo.
     */
    private static CertificatePdfInvalidException sinMemoria() {
        log.warn("Un PDF de certificado pidió más memoria de la que hay al abrirlo: se rechaza como ilegible");
        return new CertificatePdfInvalidException("no se puede abrir");
    }
}
