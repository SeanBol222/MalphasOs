package com.malphasos.malphasos.equipment.domain.exception;

/**
 * El PDF de un certificado no se pudo revisar ahora, y no por el archivo (V77): otra revisión ocupa el turno y la cola
 * está llena, la espera se acabó, o el proceso que lo abre no arrancó. 503, con cuándo volver a intentar: el archivo
 * puede estar bien, y la pantalla no tiene que pedir otro.
 */
public class CertificateInspectionUnavailableException extends RuntimeException {

    private final long segundosParaReintentar;

    public CertificateInspectionUnavailableException(long segundosParaReintentar) {
        super("El certificado no se pudo revisar ahora; inténtelo de nuevo en un momento.");
        this.segundosParaReintentar = segundosParaReintentar;
    }

    public long segundosParaReintentar() {
        return segundosParaReintentar;
    }
}
