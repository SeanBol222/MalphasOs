package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

/**
 * Las tres formas de prueba de una calibración (V70). El orden en que se declaran es el orden en que se
 * imprimen —exactitud, posiciones, repetibilidad, como en las maquetas—, y por eso una prueba no lleva un
 * orden propio: lo dice su forma.
 */
public enum CalibrationShape {

    /** Una lectura por punto, contra el valor nominal. */
    EXACTITUD,

    /** Una sola carga puesta en varias posiciones. */
    POSICIONES,

    /** Varias lecturas del mismo punto. */
    REPETIBILIDAD
}
