package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;

/**
 * Una lectura de un punto de calibración: el número que marcó el equipo —o el patrón, en una toma de un punto libre de
 * repetibilidad—, y su número de toma dentro del punto.
 *
 * <p>No dice de quién es: lo dice la lista de {@link PointRecord} en que va. En un punto con nominal el valor del
 * patrón es el de la plantilla, y en una posición, la carga de la prueba.
 */
public record PointReading(int secuencia, BigDecimal valor) {

    /** El tope de lecturas por punto que admite la plantilla (30) con holgura. */
    public static final int MAXIMA_SECUENCIA = 100;

    public PointReading {
        if (secuencia < 1 || secuencia > MAXIMA_SECUENCIA) {
            throw new IllegalArgumentException(
                    "La lectura va numerada entre 1 y " + MAXIMA_SECUENCIA + ", y se recibió " + secuencia);
        }
        if (valor == null) {
            throw new IllegalArgumentException("Una lectura necesita su valor");
        }
        valor = AmbientConditions.normalizar(valor, "una lectura");
    }
}
