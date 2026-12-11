package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

/**
 * Las tres formas de prueba de una calibración (V70). El orden en que se declaran es el orden en que se
 * imprimen —exactitud, posiciones, repetibilidad, como en las maquetas—, y por eso una prueba no lleva un
 * orden propio: lo dice su forma.
 */
public enum CalibrationShape {

    /** Una lectura por punto, contra el valor nominal o, en un punto libre, contra la lectura del patrón (V71). */
    EXACTITUD,

    /** Una sola carga puesta en varias posiciones. */
    POSICIONES,

    /** Varias lecturas del mismo punto, contra su valor nominal o contra la lectura del patrón. */
    REPETIBILIDAD
}
