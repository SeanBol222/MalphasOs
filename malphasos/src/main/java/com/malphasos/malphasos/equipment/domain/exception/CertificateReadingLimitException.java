package com.malphasos.malphasos.equipment.domain.exception;

/** Ya se leyeron con IA las que se admiten en la última hora (V77, R13): 429, con cuándo volver a intentar. */
public class CertificateReadingLimitException extends RuntimeException {

    private final long segundosParaReintentar;

    public CertificateReadingLimitException(int maximo, long segundosParaReintentar) {
        super("Ya se leyeron " + maximo + " certificados en la última hora: se puede volver a intentar en "
                + segundosParaReintentar + " segundos, o subir el PDF y escribir a mano");
        this.segundosParaReintentar = segundosParaReintentar;
    }

    public long segundosParaReintentar() {
        return segundosParaReintentar;
    }
}
