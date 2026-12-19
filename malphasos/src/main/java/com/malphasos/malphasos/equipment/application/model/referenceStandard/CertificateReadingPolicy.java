package com.malphasos.malphasos.equipment.application.model.referenceStandard;

/**
 * Cuántas lecturas con IA se admiten por hora (V77, D13): cada una cuesta, y quien pone la clave asume el costo.
 * Cuentan las que llevan modelo en los últimos 60 minutos, también las que siguen en curso.
 */
public record CertificateReadingPolicy(int maximoPorHora) {

    public CertificateReadingPolicy {
        if (maximoPorHora < 0) {
            throw new IllegalArgumentException("El tope de lecturas por hora no es negativo");
        }
    }
}
