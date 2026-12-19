package com.malphasos.malphasos.equipment.application.model.referenceStandard;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;

/** El PDF de un certificado con sus bytes, para servirlo (V77). */
public record CertificatePdf(CertificateFile archivo, byte[] contenido) {
}
