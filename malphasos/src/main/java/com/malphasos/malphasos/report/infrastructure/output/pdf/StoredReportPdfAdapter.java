package com.malphasos.malphasos.report.infrastructure.output.pdf;

import com.malphasos.malphasos.report.application.model.PrintableReport;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * El PDF de un informe cerrado se convierte una vez y se guarda (2026-12-05, pedido por el usuario). En un
 * servidor de dos vCPU cada conversión ocupa los dos núcleos, y el ZIP de una orden convertía cada informe
 * cada vez que alguien lo bajaba. Un borrador se convierte siempre, porque cambia.
 *
 * <p><b>No hay reglas de cuándo regenerar: hay una huella.</b> Un informe cerrado no cambia, pero su PDF
 * sí: la firma de quien recibe llega después del cierre, la aprobación de la orden también, y una versión
 * nueva puede cambiar la plantilla. Enumerar esas causas a mano es como se cuela un PDF viejo. En su lugar,
 * la huella es el SHA-256 del HTML que se mandaría a Gotenberg —la plantilla, las fuentes, el logo, las
 * firmas y cada dato del informe están dentro— y el PDF guardado vale solo para esa huella. Componer la hoja
 * y el HTML cuesta milisegundos; convertir, lo que se ahorra.
 *
 * <p>Lo que cambia el PDF sin cambiar el HTML —la versión de Gotenberg, o cómo {@code ClosingAtBottom} baja
 * las firmas— no entra en la huella: se cambia {@link #VERSION} a mano, y todos se regeneran al pedirse.
 */
@Primary
@Component
@RequiredArgsConstructor
public class StoredReportPdfAdapter implements ReportPdfPort {

    /** Lo que cambia el PDF sin cambiar el HTML. Cambiarlo invalida todos los guardados. */
    static final String VERSION = "gotenberg 8.38.1 · cierre con holgura de 1 px (2026-12-05)";

    private final GotenbergReportPdfAdapter conversor;
    /** El HTML de cada clase de informe con su plantilla: la huella de uno de calibración es la de su HTML. */
    private final PrintableReportRenderer renderer;
    private final ReportPdfFileStore guardados;

    @Override
    public byte[] render(PrintableReport hoja) {
        if (hoja.borrador() || hoja.idReporte() == null) {
            return conversor.render(hoja);
        }

        String huella = huella(hoja);
        Optional<byte[]> guardado = guardados.find(hoja.idReporte(), huella);
        if (guardado.isPresent()) {
            return guardado.get();
        }

        byte[] pdf = conversor.render(hoja);
        guardados.store(hoja.idReporte(), huella, pdf);

        return pdf;
    }

    String huella(PrintableReport hoja) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(VERSION.getBytes(StandardCharsets.UTF_8));
            sha.update((byte) 0);
            sha.update(renderer.render(hoja, 0).getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException imposible) {
            throw new IllegalStateException("Toda JVM trae SHA-256", imposible);
        }
    }
}
