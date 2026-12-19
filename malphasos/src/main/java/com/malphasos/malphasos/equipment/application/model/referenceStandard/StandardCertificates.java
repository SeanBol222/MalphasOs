package com.malphasos.malphasos.equipment.application.model.referenceStandard;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import java.util.List;

/**
 * Lo que la respuesta de un equipo patrón dice de sus certificados (V77, 2026-12-19): el PDF del vigente, con el
 * nombre de quien lo subió, y los anteriores, el más reciente primero, cada uno con su PDF si lo tenía.
 *
 * @param pdfVigente nulo si el certificado vigente no tiene PDF
 * @param subidoPor el nombre de quien subió el PDF vigente; nulo si fue un SuperUsuario sin ficha
 */
public record StandardCertificates(CertificateFile pdfVigente, String subidoPor, List<Previous> anteriores) {

    /** Sin PDF y sin anteriores: lo de un patrón al que nunca se le subió nada. */
    public static final StandardCertificates NINGUNO = new StandardCertificates(null, null, List.of());

    public StandardCertificates {
        anteriores = List.copyOf(anteriores);
    }

    /** Un certificado anterior con su PDF, o nulo si se había escrito a mano. */
    public record Previous(PreviousCertificate certificado, CertificateFile pdf) {
    }
}
