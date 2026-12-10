package com.malphasos.malphasos.report.domain.exception;

/**
 * Este reporte no admite una calibración: su tipo de equipo no tiene plantilla, su orden no es de calibración
 * o ya lleva lecturas de verificación. Un conflicto y no datos inválidos: el reporte y lo enviado existen y son
 * correctos, lo que no encaja es el reporte.
 */
public class CalibrationNotApplicableException extends RuntimeException {

    public CalibrationNotApplicableException(String motivo) {
        super(motivo);
    }
}
