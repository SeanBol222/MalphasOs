package com.malphasos.malphasos.equipment.domain.referenceStandard;

/** Por qué no se pudo leer un certificado (V77). No es un error HTTP: la lectura queda FALLIDA con su motivo. */
public enum CertificateReadingFailure {
    /** El documento no es un certificado de calibración, o no se leyó nada de él. */
    NO_ES_CERTIFICADO,
    /** El servicio de lectura no respondió, falló o agotó el tiempo. */
    SERVICIO_NO_RESPONDE,
    /** Respondió algo que no cumple la forma pedida. */
    RESPUESTA_INVALIDA
}
