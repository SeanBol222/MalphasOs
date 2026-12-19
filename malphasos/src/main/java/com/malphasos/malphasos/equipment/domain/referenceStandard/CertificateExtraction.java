package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.util.List;

/**
 * Lo que la IA dice que leyó en un certificado (V77), antes de pasar por la regla del servidor: textos tal como
 * vienen, números como texto y la confianza de cada dato. Nada de esto se cree sin {@link CertificateProposalRule}.
 *
 * @param puntos cada punto de calibración leído, con la unidad elegida de la lista que se le dio, u {@code OTRA}
 * @param tokensEntrada lo que costó leerlo; nulo si el servicio no lo dijo
 */
public record CertificateExtraction(
        boolean esCertificadoDeCalibracion, Field serie, Field certificado, Field laboratorio, Field fechaCalibracion,
        Field rango, Field resolucion, List<Point> puntos, Integer tokensEntrada, Integer tokensSalida) {

    /** La unidad que la IA usa cuando la que lee no está en la lista. */
    public static final String OTRA = "OTRA";

    public CertificateExtraction {
        puntos = puntos == null ? List.of() : List.copyOf(puntos);
    }

    public enum Confidence { ALTA, BAJA }

    /** Un dato: su valor como lo dice el documento, la página, y si la lectura es dudosa. */
    public record Field(String valor, Integer pagina, Confidence confianza) {

        public static final Field VACIO = new Field(null, null, Confidence.ALTA);
    }

    /** Un punto del certificado y la incertidumbre que declara en él. */
    public record Point(
            String unidad, String unidadComoAparece, String punto, String incertidumbre, String factorCobertura,
            boolean esRelativa, Integer pagina, Confidence confianza) {
    }
}
