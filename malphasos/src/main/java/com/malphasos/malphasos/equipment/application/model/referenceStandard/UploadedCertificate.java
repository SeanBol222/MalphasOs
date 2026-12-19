package com.malphasos.malphasos.equipment.application.model.referenceStandard;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;

/** Lo que queda de una subida (V77): la lectura y el archivo, tal como está guardado. */
public record UploadedCertificate(CertificateReading lectura, CertificateFile archivo) {
}
