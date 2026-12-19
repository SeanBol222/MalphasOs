package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;

/**
 * El lector de certificados no pudo (V77, D11): no es un error HTTP para quien subió el PDF, sino una lectura FALLIDA
 * con su motivo. Lleva los tokens si el servicio llegó a cobrarlos. Su mensaje nunca lleva la clave ni lo que vino en
 * el documento.
 */
public class CertificateReaderException extends RuntimeException {

    private final CertificateReadingFailure motivo;
    private final Integer tokensEntrada;
    private final Integer tokensSalida;

    public CertificateReaderException(
            CertificateReadingFailure motivo, String mensaje, Integer tokensEntrada, Integer tokensSalida) {
        super(mensaje);
        this.motivo = motivo;
        this.tokensEntrada = tokensEntrada;
        this.tokensSalida = tokensSalida;
    }

    public CertificateReadingFailure motivo() {
        return motivo;
    }

    public Integer tokensEntrada() {
        return tokensEntrada;
    }

    public Integer tokensSalida() {
        return tokensSalida;
    }
}
