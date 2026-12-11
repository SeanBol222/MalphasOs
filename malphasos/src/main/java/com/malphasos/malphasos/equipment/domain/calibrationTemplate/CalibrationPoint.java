package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un punto de una prueba y su error máximo permitido, absoluto y en la unidad del parámetro. Lleva su valor nominal,
 * el nombre de su posición o ninguno de los dos (V71): un <b>punto libre</b>, de una prueba de exactitud o de
 * repetibilidad, que se toma con la condición del momento y se compara contra la lectura del patrón que el reporte
 * anota. Nunca los dos. Dos puntos libres se muestran y se distinguen en pantalla por su orden (X1, X2…), pero su
 * identidad al volver a declarar la plantilla es la de cualquier punto —valor, posición, EMP y marca de
 * interpolado—: dos libres con el mismo EMP son intercambiables (decidido por el usuario el 2026-12-10).
 *
 * @param valor el nominal que el patrón reproduce (simulador, pesas, volumen); nulo en una posición y en un punto
 *              libre
 * @param posicion el nombre de la posición, solo en una prueba de posiciones
 *
 * @param empInterpolado la † de la maqueta de la pipeta: el editor calculó el error por interpolación, y
 *                       se guarda el valor junto con la marca
 */
public record CalibrationPoint(
        UUID id, int orden, BigDecimal valor, String posicion, BigDecimal emp, boolean empInterpolado) {
}
