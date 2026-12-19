package com.malphasos.malphasos.equipment.domain.referenceStandard;

/** En qué va la lectura de un certificado (V77). */
public enum CertificateReadingState {
    /** El PDF se subió sin leerlo, o se está leyendo. */
    SUBIDA,
    /** La IA lo leyó y propone datos, que nadie ha confirmado. */
    PROPUESTA,
    /** La IA no pudo: el archivo queda guardado y se puede escribir a mano. */
    FALLIDA,
    /** Una persona confirmó los datos y el patrón los tiene. */
    CONFIRMADA
}
