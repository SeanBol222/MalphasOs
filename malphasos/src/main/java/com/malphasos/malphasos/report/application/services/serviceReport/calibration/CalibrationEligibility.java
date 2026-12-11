package com.malphasos.malphasos.report.application.services.serviceReport.calibration;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * La regla única de cuándo un reporte es de calibración (decidida el 2026-12-10): la usan el servicio de reportes
 * —escrituras y cierre—, el de calibración, el reparto de los patrones de la orden, el compositor del informe y la
 * marca {@code calibracion} de la respuesta, de modo que ninguno la decide por su cuenta.
 *
 * <p><b>Es de calibración desde que existe</b> un borrador de una orden de calibración cuyo tipo de equipo tiene
 * plantilla declarada: no hace falta que el ingeniero escriba nada primero. Desde ese momento las lecturas y los
 * patrones de verificación se rechazan y la orden no los reparte ahí.
 *
 * <p>Dos excepciones, para no romper lo que ya existe: un reporte que <b>ya tiene su sección</b> de calibración lo
 * es siempre, y uno que <b>ya tiene lecturas o patrones de verificación</b> —de antes de esta regla— sigue el flujo
 * de verificación, porque quitárselos sería perder datos. Y uno cerrado es lo que se cerró: solo lo es si tiene su
 * sección; lo demás lo dice su documento congelado.
 *
 * <p>Las consultas —el tipo de servicio de la orden, la plantilla del tipo— llegan como proveedores y se hacen en
 * el orden en que se necesitan: un reporte con sección no consulta la orden, y uno con datos de verificación no
 * consulta nada.
 */
public final class CalibrationEligibility {

    private CalibrationEligibility() {
    }

    /**
     * La plantilla con la que se calibra el reporte, si lo es; vacío si sigue el flujo de verificación.
     *
     * <p>Con sección y sin plantilla declarada devuelve la plantilla sin declarar —un reporte que ya empezó a
     * calibrarse no deja de serlo porque el catálogo la haya vaciado— y deja a quien llama decir qué hacer con ella.
     *
     * @param tipoServicio el tipo de servicio de la orden del reporte
     * @param plantilla la plantilla de calibración del tipo del equipo
     */
    public static Optional<CalibrationTemplate> templateFor(
            ServiceReport reporte, Supplier<ServiceType> tipoServicio, Supplier<CalibrationTemplate> plantilla) {

        if (reporte.esDeCalibracion()) {
            return Optional.of(plantilla.get());
        }
        if (reporte.getEstado() != ReportState.BORRADOR) {
            return Optional.empty();
        }
        if (!reporte.lecturasActivas().isEmpty() || !reporte.patronesActivos().isEmpty()) {
            return Optional.empty();
        }
        if (tipoServicio.get() != ServiceType.CALIBRACION) {
            return Optional.empty();
        }

        return Optional.of(plantilla.get()).filter(CalibrationTemplate::declarada);
    }
}
