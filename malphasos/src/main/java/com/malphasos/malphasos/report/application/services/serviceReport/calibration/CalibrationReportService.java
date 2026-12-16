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
import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.application.ports.input.CalibrationReportServicePort;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * <p><b>Cuándo un reporte admite una calibración</b> lo decide {@link CalibrationEligibility}, la misma regla que
 * usan el cierre, el reparto de los patrones de la orden y el informe: ya tiene su sección, o es un borrador de una
 * orden de calibración cuyo tipo tiene plantilla y no tiene lecturas de verificación. Si no, se sigue el flujo de
 * siempre y esto responde 409.
 *
 * <p>El día es el del reloj de la aplicación, no el del servidor: la zona es la de la empresa.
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
    private final ServiceReportServicePort serviceReportServicePort;
    private final CalibrationSnapshots calibrationSnapshots;
    private final Clock reloj;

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
     * punto sea uno de sus puntos, que ninguna lectura pase del número que su prueba declara y que la lectura del
     * patrón venga solo en un punto libre (V71). La unidad no viaja: es la del parámetro.
     *
     * <p>Sin puntos se borran las lecturas y queda la resolución (2026-12-11); que la resolución venga siempre lo
     * exige el agregado, que es quien guarda la regla.
     */
    @Override
    @Transactional
    public ServiceReport recordParameter(RecordCalibrationParameterCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        CalibrationTemplate plantilla = plantillaParaCalibrar(reporte);
        CalibrationParameter parametro = parametroDe(plantilla, command.idParametro());

        // En la forma que lee la evaluación, para que la regla del punto libre sea la misma al escribir y al leer.
        Map<UUID, CalibrationSnapshot.Test> pruebaPorPunto = new HashMap<>();
        Map<UUID, CalibrationSnapshot.Point> puntosDeLaPlantilla = new HashMap<>();
        parametro.pruebas().stream().map(CalibrationSnapshots::prueba).forEach(prueba -> prueba.puntos()
                .forEach(punto -> {
                    pruebaPorPunto.put(punto.id(), prueba);
                    puntosDeLaPlantilla.put(punto.id(), punto);
                }));

        List<PointRecord> puntos = command.puntos().stream()
                .map(punto -> traducir(parametro, pruebaPorPunto, puntosDeLaPlantilla, punto))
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
            throw new IllegalArgumentException("El patrón " + patron.getNombre() + " (" + patron.getSerie()
                    + ") está retirado: no se calibra con él");
        }

        boolean admitido = calibrationParameterStandardsServicePort.standardsOfTemplate(plantilla).stream()
                .anyMatch(declarados -> declarados.getIdParametro().equals(parametro.id())
                        && declarados.admite(patron.getId()));
        if (!admitido) {
            throw new IllegalArgumentException("El patrón " + patron.getNombre() + " (" + patron.getSerie()
                    + ") no es de los que el catálogo admite para el parámetro «" + parametro.nombre()
                    + "»: hay que declararlo antes en los patrones del parámetro, en el catálogo");
        }

        StandardUncertainty incertidumbre = patron.incertidumbreEn(parametro.idUnidad())
                .orElseThrow(() -> new IllegalArgumentException("El patrón " + patron.getNombre() + " ("
                        + patron.getSerie() + ") no declara incertidumbre en la unidad del parámetro «"
                        + parametro.nombre() + "»: sin ella no se puede calcular la incertidumbre. Se declara en el"
                        + " catálogo de patrones"));

        reporte.useCalibrationStandard(parametro.id(), parametro.idUnidad(),
                CalibrationStandardCopies.copyOf(patron, incertidumbre, LocalDate.now(reloj), false));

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

    /**
     * Compone la calibración. Un borrador que todavía no tiene sección pero que la admitiría se enseña vacío:
     * la pantalla pinta la plantilla antes de que el ingeniero escriba nada.
     *
     * <p>De dónde sale lo dice {@link CalibrationSource}: un reporte cerrado responde con lo que congeló su
     * cierre —la plantilla y, desde la versión 4 del documento, los resultados (2026-12-11)— sin consultar la
     * plantilla de hoy ni volver a calcular; un borrador, con la plantilla de hoy y contra el día de hoy.
     */
    @Override
    @Transactional(readOnly = true)
    public CalibrationView view(UUID id, ReadScope alcance) {
        ServiceReport reporte = serviceReportServicePort.findById(id, alcance);

        CalibrationSource.Outcome resultado = CalibrationSource.of(reporte,
                () -> calibrationSnapshots.of(plantillaParaCalibrar(reporte)),
                plantilla -> resolucionesAnteriores(reporte, plantilla),
                LocalDate.now(reloj));
        CalibrationSnapshot plantilla = resultado.plantilla();

        return new CalibrationView(reporte.getId(), reporte.getEstado(), resultado.congelado(), plantilla.metodo(),
                plantilla.reglaDecision(), plantilla.calculo(), resultado.evaluacion());
    }

    /**
     * La resolución con que se calibró cada parámetro la última vez que se cerró un reporte de este equipo (D8,
     * 2026-12-10). Es solo una sugerencia: la resolución es un dato del equipo que se lee de su placa y casi
     * nunca cambia, pero no se asume, y no se guarda hasta que el ingeniero la registre. Solo cuenta si el
     * parámetro conserva la unidad, y solo en un borrador: en uno cerrado ya no hay nada que sugerir.
     */
    private Map<UUID, BigDecimal> resolucionesAnteriores(ServiceReport reporte, CalibrationSnapshot plantilla) {
        if (reporte.getEstado() != ReportState.BORRADOR) {
            return Map.of();
        }

        List<ServiceReport> cerrados = serviceReportPersistencePort.findByEquipment(reporte.getIdEquipoCliente()).stream()
                .filter(ServiceReport::isEstadoActivo)
                .filter(otro -> otro.getEstado() == ReportState.FINALIZADO && otro.getFinalizado() != null)
                .filter(otro -> otro.getCalibracion() != null && !otro.getId().equals(reporte.getId()))
                .sorted(Comparator.comparing(ServiceReport::getFinalizado).reversed())
                .toList();

        Map<UUID, BigDecimal> anteriores = new HashMap<>();
        for (CalibrationSnapshot.Parameter parametro : plantilla.parametros()) {
            for (ServiceReport cerrado : cerrados) {
                ParameterRecord guardado = cerrado.getCalibracion().parametro(parametro.id()).orElse(null);
                if (guardado != null && guardado.resolucion() != null && guardado.idUnidad().equals(parametro.idUnidad())) {
                    anteriores.put(parametro.id(), guardado.resolucion());
                    break;
                }
            }
        }

        return anteriores;
    }

    private static CalibrationParameter parametroDe(CalibrationTemplate plantilla, UUID idParametro) {
        return plantilla.parametroPorId(idParametro).orElseThrow(
                () -> new CalibrationParameterNotFoundException(plantilla.getId(), idParametro));
    }

    /**
     * Un punto enviado, comprobado contra el de la plantilla. Trae lo del patrón, las lecturas del equipo o las dos:
     * un punto libre con lecturas y sin las del patrón se admite, porque es un borrador a medias, y lo que falta lo
     * dice la evaluación. Lo mismo una toma con solo el patrón o solo el equipo (2026-12-15).
     */
    private static PointRecord traducir(
            CalibrationParameter parametro,
            Map<UUID, CalibrationSnapshot.Test> pruebaPorPunto,
            Map<UUID, CalibrationSnapshot.Point> puntosDeLaPlantilla,
            RecordCalibrationParameterCommand.Point punto) {

        CalibrationSnapshot.Test prueba = punto.idPunto() == null ? null : pruebaPorPunto.get(punto.idPunto());
        if (prueba == null) {
            throw new IllegalArgumentException("El punto " + punto.idPunto() + " no es un punto de la plantilla del"
                    + " parámetro «" + parametro.nombre() + "»");
        }
        List<RecordCalibrationParameterCommand.Reading> lecturas = punto.lecturas();
        List<RecordCalibrationParameterCommand.Reading> lecturasPatron = punto.lecturasPatron();
        CalibrationSnapshot.Point dePlantilla = puntosDeLaPlantilla.get(punto.idPunto());
        boolean libre = prueba.admiteLecturaPatron(dePlantilla);
        boolean porToma = prueba.admitePatronPorToma(dePlantilla);
        if (lecturas.isEmpty() && punto.lecturaPatron() == null && lecturasPatron.isEmpty()) {
            // Solo se nombra lo que el punto admite: pedir la lectura del patrón en un nominal o en una posición
            // invitaría a enviar lo que después se rechaza.
            throw new IllegalArgumentException("El punto " + punto.idPunto() + (libre
                    ? " no trae la lectura del patrón ni ninguna lectura del equipo"
                    : porToma ? " no trae ninguna lectura del patrón ni del equipo"
                    : " no trae ninguna lectura del equipo"));
        }
        if (punto.lecturaPatron() != null && !libre) {
            // Por qué no la admite, que es lo que el ingeniero necesita para corregirlo.
            throw new IllegalArgumentException("El punto " + punto.idPunto() + " del parámetro «" + parametro.nombre()
                    + (CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma())
                            ? "» es una posición: se compara contra la carga de la prueba y no lleva lectura del patrón"
                            : porToma
                                    ? "» es de repetibilidad: el patrón se lee en cada toma, en lecturasPatron, y no"
                                            + " una vez por punto"
                                    : "» tiene valor nominal: se compara contra él y no lleva lectura del patrón"));
        }
        if (!lecturasPatron.isEmpty() && !porToma) {
            throw new IllegalArgumentException("El punto " + punto.idPunto() + " del parámetro «" + parametro.nombre()
                    + (libre
                            ? "» es de exactitud: el patrón se lee una vez por punto, en lecturaPatron"
                            : CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma())
                                    ? "» es una posición: se compara contra la carga de la prueba y no lleva lecturas"
                                            + " del patrón"
                                    : "» tiene valor nominal: se compara contra él y no lleva lecturas del patrón"));
        }

        int repeticiones = prueba.repeticiones();
        exigirSecuencias(parametro, punto, lecturas, repeticiones, " lecturas, y se recibió la número ");
        exigirSecuencias(parametro, punto, lecturasPatron, repeticiones,
                " lecturas, y se recibió la del patrón número ");

        return new PointRecord(punto.idPunto(), punto.lecturaPatron(),
                lecturas.stream().map(l -> new PointReading(l.secuencia(), l.valor())).toList(),
                lecturasPatron.stream().map(l -> new PointReading(l.secuencia(), l.valor())).toList());
    }

    /** Ninguna lectura —del equipo o del patrón— pasa de las que su prueba declara. */
    private static void exigirSecuencias(
            CalibrationParameter parametro,
            RecordCalibrationParameterCommand.Point punto,
            List<RecordCalibrationParameterCommand.Reading> lecturas,
            int repeticiones,
            String recibida) {
        for (RecordCalibrationParameterCommand.Reading lectura : lecturas) {
            if (lectura.secuencia() > repeticiones) {
                throw new IllegalArgumentException("El punto " + punto.idPunto() + " del parámetro «"
                        + parametro.nombre() + "» declara " + repeticiones + recibida + lectura.secuencia());
            }
        }
    }

    // ---------------------------------------------------------------------------

    /**
     * La plantilla del tipo del equipo del reporte, si el reporte admite una calibración.
     *
     * @throws CalibrationNotApplicableException si el tipo no tiene plantilla, si el reporte no es de una orden de
     *     calibración, o si ya tiene lecturas o patrones de verificación
     */
    CalibrationTemplate plantillaParaCalibrar(ServiceReport reporte) {
        UUID idTipo = idTipoDe(reporte.getIdEquipoCliente());
        CalibrationTemplate plantilla = calibrationTemplateServicePort.templateOf(idTipo);

        if (!plantilla.declarada()) {
            throw new CalibrationNotApplicableException(
                    "El tipo de equipo de este reporte no tiene plantilla de calibración: se declara en el catálogo");
        }

        Optional<CalibrationTemplate> admitida = CalibrationEligibility.templateFor(reporte,
                () -> workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted())
                        .getTipoServicio(),
                () -> plantilla);
        if (admitida.isPresent()) {
            return plantilla;
        }

        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());
        if (orden.getTipoServicio() != ServiceType.CALIBRACION) {
            throw new CalibrationNotApplicableException("La orden " + orden.numero() + " no es de calibración: un"
                    + " reporte solo se calibra en una orden de ese tipo");
        }

        throw new CalibrationNotApplicableException("Este reporte ya tiene lecturas o patrones de verificación, o ya"
                + " está cerrado: no se mezclan con una calibración");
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
