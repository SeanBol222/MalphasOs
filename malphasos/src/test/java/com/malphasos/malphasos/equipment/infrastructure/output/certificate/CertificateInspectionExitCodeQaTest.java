package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una respuesta bien formada no basta si el hijo terminó mal (QA, D15): un hijo que escribe «abre, 1 página» y sale con
 * un código distinto de cero —se cayó después de contestar, o no es el hijo de verdad— no se cree. Con la comprobación
 * del código de salida quitada, esta prueba falla.
 */
class CertificateInspectionExitCodeQaTest {

    /** Contesta una respuesta válida, «abre, 1 página, sin cifrar», y sale con 5. */
    static final class ContestaYSaleMal {
        public static void main(String[] args) throws IOException {
            DataOutputStream salida = new DataOutputStream(System.out);
            salida.write(CertificateInspectionChild.MAGIA);
            salida.writeByte(CertificateInspectionChild.ABRE);
            salida.writeInt(1);
            salida.writeByte(0);
            salida.writeInt(0);
            salida.flush();
            Runtime.getRuntime().halt(5);
        }
    }

    @Test
    @DisplayName("una respuesta válida de un hijo que sale con un código distinto de cero responde «no se puede leer»")
    void contestaYSaleMal() {
        IsolatedCertificateInspector inspector = HijosFalsos.inspector(ContestaYSaleMal.class, Duration.ofSeconds(20));

        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.conPaginas(1, "sale-mal")))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }
}
