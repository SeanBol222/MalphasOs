package com.malphasos.malphasos.report.application.services.serviceReport;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationEligibility;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationStandardCopies;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Pone y quita en un reporte los patrones que le llegan de su orden (V60, 2026-11-19).
 *
 * <p>Un patrón de la orden va a <b>cada verificación vigente del tipo que el catálogo le permite</b>: el
 * simulador de presión, a la de presión del monitor y no a su frecuencia. Llega marcado
 * {@code desdeOrden}. Quitarlo de la orden lo saca solo de donde llegó por ella: lo que el ingeniero puso a
 * mano se queda aunque sea el mismo patrón.
 *
 * <p><b>En un reporte de calibración, a los parámetros de la plantilla</b> (lote 2, 2026-12-10), no a las
 * verificaciones: el reporte de una calibración no lleva patrones de verificación, y uno que los recibiera por la
 * orden no podría registrar sus condiciones. Cuándo es de calibración lo dice {@link CalibrationEligibility}, la regla
 * que comparten todos. Un patrón de la orden llega a cada parámetro que el catálogo le admite
 * <b>si está activo, vigente hoy y declara su incertidumbre en la unidad del parámetro</b>; el que no cumple no
 * llega, y el ingeniero lo elige a mano si lo necesita —lo que se rechaza al elegirlo, no se cuela por la orden—. Llega
 * como una copia con la ficha y la incertidumbre de hoy, marcada {@code desdeOrden}, como la que el ingeniero
 * toma al elegirlo. Un tipo sin plantilla se sigue por las verificaciones, aunque la orden sea de calibración.
 *
 * <p>Lo usan las dos puertas que tocan un borrador desde la orden: abrirlo, con lo que la orden ya lleva, y
 * cambiar los patrones de la orden, con lo que cambió.
 */
@Component
public class WorkOrderStandardsDistributor {

    private final VerificationStandardsServicePort verificationStandardsServicePort;
    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    private final CalibrationTemplateServicePort calibrationTemplateServicePort;
    private final ReferenceStandardServicePort referenceStandardServicePort;
    private final Clock reloj;

    /** El día es el de la zona de la empresa y no el del servidor, como en el catálogo de patrones de la orden. */
    @Autowired
    public WorkOrderStandardsDistributor(
            VerificationStandardsServicePort verificationStandardsServicePort,
            CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort,
            CalibrationTemplateServicePort calibrationTemplateServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            @Value("${app.time-zone:America/Bogota}") String zona) {
        this(verificationStandardsServicePort, calibrationParameterStandardsServicePort,
                calibrationTemplateServicePort, referenceStandardServicePort, Clock.system(ZoneId.of(zona)));
    }

    public WorkOrderStandardsDistributor(
            VerificationStandardsServicePort verificationStandardsServicePort,
            CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort,
            CalibrationTemplateServicePort calibrationTemplateServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            Clock reloj) {
        this.verificationStandardsServicePort = verificationStandardsServicePort;
        this.calibrationParameterStandardsServicePort = calibrationParameterStandardsServicePort;
        this.calibrationTemplateServicePort = calibrationTemplateServicePort;
        this.referenceStandardServicePort = referenceStandardServicePort;
        this.reloj = reloj;
    }

    /**
     * Pone los puestos y quita los quitados. No guarda: lo hace quien llama, con los eventos del reporte.
     *
     * @param tipoServicio el de la orden: decide si los patrones van a las verificaciones o a los parámetros de
     *     calibración
     */
    public void apply(
            ServiceReport reporte, UUID idTipoEquipo, ServiceType tipoServicio, Set<UUID> puestos, Set<UUID> quitados) {
        // Lo puesto a mano no sale: lo deciden withdrawFromWorkOrder y su gemelo de calibración, que solo quitan lo
        // que llegó por la orden.
        if (!quitados.isEmpty()) {
            reporte.patronesActivos().stream()
                    .filter(usado -> quitados.contains(usado.idEquipoPatron()))
                    .toList()
                    .forEach(usado -> reporte.withdrawFromWorkOrder(usado.idVerificacion(), usado.idEquipoPatron()));
            retirarDeLosParametros(reporte, quitados);
        }

        if (puestos.isEmpty()) {
            return;
        }

        // La regla de cuando un reporte es de calibracion es una sola, la de CalibrationEligibility: si lo es, los
        // patrones van a los parametros y nunca a las verificaciones, que ese reporte no lleva.
        Optional<CalibrationTemplate> plantilla = CalibrationEligibility.templateFor(reporte, () -> tipoServicio,
                () -> calibrationTemplateServicePort.templateOf(idTipoEquipo));
        if (plantilla.isPresent()) {
            alosParametros(reporte, plantilla.get(), puestos);

            return;
        }

        for (VerificationStandards verificacion : verificationStandardsServicePort.standardsOf(idTipoEquipo)) {
            puestos.stream()
                    .filter(verificacion::admite)
                    .sorted()
                    .forEach(patron -> reporte.receiveFromWorkOrder(verificacion.getIdVerificacion(), patron));
        }
    }

    private void retirarDeLosParametros(ServiceReport reporte, Set<UUID> quitados) {
        if (!reporte.esDeCalibracion()) {
            return;
        }

        for (ParameterRecord parametro : reporte.getCalibracion().parametros()) {
            for (CalibrationStandardCopy copia : List.copyOf(parametro.patrones())) {
                if (copia.desdeOrden() && quitados.contains(copia.id())) {
                    reporte.withdrawCalibrationStandardFromWorkOrder(parametro.idParametro(), copia.id());
                }
            }
        }
    }

    private void alosParametros(ServiceReport reporte, CalibrationTemplate plantilla, Set<UUID> puestos) {
        LocalDate hoy = LocalDate.now(reloj);
        List<CalibrationParameterStandards> admitidos =
                calibrationParameterStandardsServicePort.standardsOf(plantilla.getIdTipoEquipo());

        for (UUID idPatron : puestos.stream().sorted().toList()) {
            ReferenceStandard patron = referenceStandardServicePort.findById(idPatron);

            for (CalibrationParameterStandards delParametro : admitidos) {
                if (!delParametro.admite(idPatron)) {
                    continue;
                }
                Optional<CalibrationParameter> parametro = plantilla.parametroPorId(delParametro.getIdParametro());
                if (parametro.isEmpty()) {
                    continue;
                }
                // Activo, vigente hoy y con U en la unidad del parametro: la misma regla con la que la orden decide si
                // pone sola el unico patron de un tipo, para que lo que pone sola sea lo que llega.
                Optional<StandardUncertainty> incertidumbre =
                        patron.incertidumbreParaCalibrarEl(hoy, parametro.get().idUnidad());
                if (incertidumbre.isEmpty()) {
                    continue;
                }

                reporte.receiveCalibrationStandardFromWorkOrder(parametro.get().id(), parametro.get().idUnidad(),
                        CalibrationStandardCopies.copyOf(patron, incertidumbre.get(), hoy, true));
            }
        }
    }
}
