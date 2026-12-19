package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lo que la IA propone de un certificado, ya pasado por la regla del servidor (V77, D10): nada se inventa, lo que no
 * vino o no es válido queda nulo, y lo dudoso lo dice. Es un dato: se guarda como JSON y se muestra como texto. El
 * vencimiento nunca se propone (R6).
 */
public record CertificateProposal(
        Serial serie,
        Read<String> certificado,
        Read<String> empresaCalibradora,
        Read<LocalDate> fechaCalibracion,
        Read<String> rango,
        Read<String> resolucion,
        List<Uncertainty> incertidumbres) {

    public CertificateProposal {
        incertidumbres = List.copyOf(incertidumbres);
    }

    /** Un dato leído: su valor, si sirve; la página de la que salió; y si hay que revisarlo. */
    public record Read<T>(T valor, Integer pagina, boolean dudoso) {
    }

    /** La serie leída, y si es la del patrón, comparadas sin espacios, sin guiones y sin mayúsculas. */
    public record Serial(String valor, Integer pagina, boolean coincide) {
    }

    /**
     * La incertidumbre propuesta para una unidad: la mayor de los puntos de esa unidad (D4).
     *
     * @param idUnidad nulo si la unidad leída no está en el catálogo
     * @param incertidumbre nula si no se pudo decidir
     * @param punto el punto del que salió, como lo dice el certificado
     */
    public record Uncertainty(
            UUID idUnidad, String unidadLeida, BigDecimal incertidumbre, BigDecimal factorCobertura, Integer pagina,
            String punto, int puntosLeidos, boolean dudoso, String nota) {
    }
}
