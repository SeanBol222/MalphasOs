package com.malphasos.malphasos.equipment.domain.exception;

/**
 * Un tipo con borradores de calibración abiertos con datos no entra ni sale de una calibración, ni se retira la
 * calibración que lo calibra (E6, V75): esos borradores citan los parámetros y los puntos de la calibración de
 * hoy, y cambiársela a mitad los dejaría citando otra. Se cierran o se retiran antes.
 */
public class CalibrationTemplateTypeInOpenReportsException extends RuntimeException {

    public CalibrationTemplateTypeInOpenReportsException(String tipo, int reportes) {
        super("El tipo de equipo «" + tipo + "» tiene " + reportes
                + (reportes == 1 ? " reporte abierto" : " reportes abiertos")
                + " con datos de calibración. Ciérrelos o retírelos antes de cambiar su calibración");
    }
}
