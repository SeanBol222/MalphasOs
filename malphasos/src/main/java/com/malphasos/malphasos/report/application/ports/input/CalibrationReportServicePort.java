package com.malphasos.malphasos.report.application.ports.input;

import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.util.UUID;

/**
 * La calibración de un reporte de servicio (lote 2, 2026-12-10): condiciones ambientales, resolución y
 * lecturas por parámetro de la plantilla del tipo, y los patrones con que se calibró.
 *
 * <p>Es la mitad de escritura y de lectura de la sección de calibración del reporte; cerrarlo sigue siendo
 * {@code ServiceReportServicePort.finish}, que añade las reglas de completitud de una calibración.
 */
public interface CalibrationReportServicePort {

    /**
     * Registra las condiciones ambientales, y con ellas el reporte entra en modo calibración.
     *
     * @throws com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException si el reporte
     *     no admite una calibración
     */
    ServiceReport recordConditions(RecordCalibrationConditionsCommand command);

    /**
     * Registra la resolución del equipo y las lecturas de un parámetro, sustituyendo las que hubiera. Lo
     * enviado tiene que ser de la plantilla: el parámetro, sus puntos y el número de lecturas por punto.
     */
    ServiceReport recordParameter(RecordCalibrationParameterCommand command);

    /**
     * Pone un equipo patrón en un parámetro, copiando su ficha y la incertidumbre y el factor k que su
     * certificado declara para la unidad del parámetro (D1). Elegirlo otra vez refresca la copia.
     */
    ServiceReport useStandard(UseCalibrationStandardCommand command);

    /** Quita un equipo patrón de un parámetro; los puntos que lo citaban se quedan sin patrón. */
    ServiceReport removeStandard(RemoveCalibrationStandardCommand command);

    /**
     * La calibración de un reporte, compuesta: en vivo de la plantilla de hoy si es un borrador, de la que se
     * congeló al cerrar si no. Con el alcance del propio reporte.
     *
     * @throws com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException si el reporte no
     *     es de una calibración
     */
    CalibrationView view(UUID id, ReadScope alcance);
}
