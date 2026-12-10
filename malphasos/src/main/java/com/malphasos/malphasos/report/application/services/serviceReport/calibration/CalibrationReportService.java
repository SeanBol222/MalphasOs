package com.malphasos.malphasos.report.application.services.serviceReport.calibration;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.report.application.ports.input.CalibrationReportServicePort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La calibración de un reporte: lo que el ingeniero escribe y las reglas cruzadas que lo acotan
 * (lote 2, 2026-12-10).
 *
 * <p><b>Es un servicio aparte de {@code ServiceReportService}</b>, que ya pasa de mil líneas, y por lo mismo
 * que la calibración es una sección aparte del reporte: nada de esto se mezcla con las lecturas de
 * verificación. Lo que sí comparte con él es el momento —un reporte solo se escribe con su orden empezada y
 * sin cancelar— y la manera de llegar al tipo del equipo.
 *
 * <p><b>Cuándo un reporte admite una calibración</b>: si ya tiene su sección, o si su orden es de calibración,
 * el tipo de su equipo tiene una plantilla declarada y no tiene lecturas de verificación vigentes. Si no, se
 * sigue el flujo de siempre y esto responde 409.
 */
@Service
@RequiredArgsConstructor
public class CalibrationReportService implements CalibrationReportServicePort {

    private final ServiceReportPersistencePort serviceReportPersistencePort;
    private final WorkOrderServicePort workOrderServicePort;
    private final ClientEquipmentServicePort clientEquipmentServicePort;
    private final ModelServicePort modelServicePort;
    private final EquipmentServicePort equipmentServicePort;
    private final CalibrationTemplateServicePort calibrationTemplateServicePort;
    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    private final ReferenceStandardServicePort referenceStandardServicePort;
    private final EventDispatcherPort eventDispatcherPort;

    @Override
    @Transactional
    public ServiceReport recordConditions(RecordCalibrationConditionsCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        plantillaParaCalibrar(reporte);

        reporte.recordConditions(new AmbientConditions(command.temperaturaInicial(), command.temperaturaFinal(),
                command.humedadInicial(), command.humedadFinal(), command.presion()));

        return persistAndPublish(reporte);
    }

    /**
     * Las lecturas de un parámetro, comprobadas contra la plantilla: que el parámetro sea de ella, que cada
     * punto sea uno de sus puntos y que ninguna lectura pase del número que su prueba declara. La unidad no
     * viaja: es la del parámetro.
     */
    @Override
    @Transactional
    public ServiceReport recordParameter(RecordCalibrationParameterCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        CalibrationTemplate plantilla = plantillaParaCalibrar(reporte);
        CalibrationParameter parametro = parametroDe(plantilla, command.idParametro());

        if (command.puntos() == null || command.puntos().isEmpty()) {
            throw new IllegalArgumentException("Registrar un parametro de calibracion sin lecturas no es registrar nada");
        }

        Map<UUID, Integer> repeticionesPorPunto = new HashMap<>();
        parametro.pruebas().forEach(prueba -> prueba.puntos()
                .forEach(punto -> repeticionesPorPunto.put(punto.id(), prueba.repeticiones())));

        List<PointRecord> puntos = command.puntos().stream()
                .map(punto -> traducir(parametro, repeticionesPorPunto, punto))
                .toList();

        reporte.recordCalibration(parametro.id(), parametro.idUnidad(), command.resolucion(), puntos);

        return persistAndPublish(reporte);
    }

    /**
     * Pone un equipo patrón en un parámetro, copiando lo que el catálogo dice hoy de él (D1, 2026-12-10).
     *
     * <p>Tres cosas se comprueban aquí porque el agregado no las ve: que el patrón esté activo, que sea de los
     * que el catálogo admite para <b>ese parámetro</b> —como con las verificaciones, V60: con qué se calibra cada
     * parámetro lo dice el catálogo y el ingeniero no escoge entre todos—, y que su certificado declare una
     * incertidumbre <b>en la unidad del parámetro</b>, porque sin ella no hay incertidumbre que calcular.
     *
     * <p>Uno vencido sí se puede elegir, como con las verificaciones: la vigencia se comprueba al cerrar,
     * contra el día del servicio, sobre la copia.
     */
    @Override
    @Transactional
    public ServiceReport useStandard(UseCalibrationStandardCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        CalibrationTemplate plantilla = plantillaParaCalibrar(reporte);
        CalibrationParameter parametro = parametroDe(plantilla, command.idParametro());
        ReferenceStandard patron = referenceStandardServicePort.findById(command.idEquipoPatron());

        if (!patron.isEstadoActivo()) {
            throw new IllegalArgumentException("El patron " + patron.getNombre() + " (" + patron.getSerie()
                    + ") esta retirado: no se calibra con el");
        }

        boolean admitido = calibrationParameterStandardsServicePort.standardsOf(plantilla.getIdTipoEquipo()).stream()
                .anyMatch(declarados -> declarados.getIdParametro().equals(parametro.id())
                        && declarados.admite(patron.getId()));
        if (!admitido) {
            throw new IllegalArgumentException("El patron " + patron.getNombre() + " (" + patron.getSerie()
                    + ") no es de los que el catalogo admite para el parametro «" + parametro.nombre()
                    + "»: hay que declararlo antes en los patrones del parametro, en el catalogo");
        }

        StandardUncertainty incertidumbre = CalibrationStandardCopies.uncertaintyFor(patron, parametro.idUnidad())
                .orElseThrow(() -> new IllegalArgumentException("El patron " + patron.getNombre() + " ("
                        + patron.getSerie() + ") no declara incertidumbre en la unidad del parametro «"
                        + parametro.nombre() + "»: sin ella no se puede calcular la incertidumbre. Se declara en el"
                        + " catalogo de patrones"));

        reporte.useCalibrationStandard(parametro.id(), parametro.idUnidad(),
                CalibrationStandardCopies.copyOf(patron, incertidumbre, LocalDate.now(), false));

        return persistAndPublish(reporte);
    }

    /**
     * Quita un patrón de un parámetro. No consulta el catálogo: quitar lo que no está no hace nada, y lo que
     * está ya pasó por las comprobaciones al ponerlo.
     */
    @Override
    @Transactional
    public ServiceReport removeStandard(RemoveCalibrationStandardCommand command) {
        ServiceReport reporte = paraEscribir(command.id());

        reporte.removeCalibrationStandard(command.idParametro(), command.idEquipoPatron());

        return persistAndPublish(reporte);
    }

    private static CalibrationParameter parametroDe(CalibrationTemplate plantilla, UUID idParametro) {
        return plantilla.parametroPorId(idParametro).orElseThrow(
                () -> new CalibrationParameterNotFoundException(plantilla.getIdTipoEquipo(), idParametro));
    }

    private static PointRecord traducir(
            CalibrationParameter parametro,
            Map<UUID, Integer> repeticionesPorPunto,
            RecordCalibrationParameterCommand.Point punto) {

        Integer repeticiones = punto.idPunto() == null ? null : repeticionesPorPunto.get(punto.idPunto());
        if (repeticiones == null) {
            throw new IllegalArgumentException("El punto " + punto.idPunto() + " no es un punto de la plantilla del"
                    + " parametro «" + parametro.nombre() + "»");
        }
        if (punto.lecturas() == null || punto.lecturas().isEmpty()) {
            throw new IllegalArgumentException("El punto " + punto.idPunto() + " no trae ninguna lectura");
        }

        for (RecordCalibrationParameterCommand.Reading lectura : punto.lecturas()) {
            if (lectura.secuencia() > repeticiones) {
                throw new IllegalArgumentException("El punto " + punto.idPunto() + " del parametro «"
                        + parametro.nombre() + "» declara " + repeticiones + " lecturas, y se recibio la numero "
                        + lectura.secuencia());
            }
        }

        return new PointRecord(punto.idPunto(), punto.idPatron(),
                punto.lecturas().stream().map(l -> new PointReading(l.secuencia(), l.valor())).toList());
    }

    // ---------------------------------------------------------------------------

    /**
     * La plantilla del tipo del equipo del reporte, si el reporte admite una calibración.
     *
     * @throws CalibrationNotApplicableException si el tipo no tiene plantilla, si el reporte no es de una orden de
     *     calibración, o si ya tiene lecturas o patrones de verificación
     */
    CalibrationTemplate plantillaParaCalibrar(ServiceReport reporte) {
        CalibrationTemplate plantilla = calibrationTemplateServicePort.templateOf(idTipoDe(reporte.getIdEquipoCliente()));

        if (!plantilla.declarada()) {
            throw new CalibrationNotApplicableException(
                    "El tipo de equipo de este reporte no tiene plantilla de calibracion: se declara en el catalogo");
        }
        if (reporte.esDeCalibracion()) {
            return plantilla;
        }

        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());
        if (orden.getTipoServicio() != ServiceType.CALIBRACION) {
            throw new CalibrationNotApplicableException("La orden " + orden.numero() + " no es de calibracion: un"
                    + " reporte solo se calibra en una orden de ese tipo");
        }
        if (!reporte.lecturasActivas().isEmpty() || !reporte.patronesActivos().isEmpty()) {
            throw new CalibrationNotApplicableException("Este reporte ya tiene lecturas o patrones de verificacion:"
                    + " no se mezclan con una calibracion");
        }

        return plantilla;
    }

    /**
     * El reporte, para escribir en él: con su orden empezada y sin cancelar. La misma regla que el servicio de
     * reportes: un reporte cuenta lo que se hizo, y en una orden sin empezar no se ha hecho nada.
     */
    ServiceReport paraEscribir(UUID id) {
        ServiceReport reporte = serviceReportPersistencePort.findById(id)
                .orElseThrow(() -> new ServiceReportNotFoundException(id));
        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());

        if (!orden.isEstadoActivo()) {
            throw new IllegalStateException("No se escribe en un reporte de una orden cancelada: " + orden.getId());
        }
        if (orden.getEstadoEjecucion() == ExecutionState.CREADA) {
            throw new IllegalStateException("La orden " + orden.numero() + " no ha empezado: un reporte cuenta"
                    + " lo que se hizo, y todavia no se ha hecho nada");
        }

        return reporte;
    }

    /** El tipo del equipo, caminando unidad → modelo → equipo del catálogo. */
    UUID idTipoDe(UUID idEquipoCliente) {
        ClientEquipment unidad = clientEquipmentServicePort.findById(idEquipoCliente, ReadScope.unrestricted());
        UUID idEquipoCatalogo = modelServicePort.findById(unidad.getIdModelo()).getIdEquipo();

        return equipmentServicePort.findById(idEquipoCatalogo).getIdTipoEquipo();
    }

    /** Persiste y publica los eventos del agregado recibido, no los del devuelto: ese viene sin ninguno. */
    ServiceReport persistAndPublish(ServiceReport reporte) {
        ServiceReport guardado = serviceReportPersistencePort.save(reporte);
        reporte.pullEvents().forEach(eventDispatcherPort::dispatch);

        return guardado;
    }
}
