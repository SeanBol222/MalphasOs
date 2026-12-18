package com.malphasos.malphasos.report.application.services.serviceReport;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationEligibility;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.exception.ReceiverNotSupervisorException;
import com.malphasos.malphasos.client.domain.client.ClientSupervisor;
import com.malphasos.malphasos.client.application.ports.input.ClientDocumentContactsPort;
import com.malphasos.malphasos.client.application.ports.input.ClientServicePort;
import com.malphasos.malphasos.client.application.ports.input.ClientOwnershipPort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.company.application.ports.input.ServiceCompanyServicePort;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentTypeServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ProtocolServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.report.application.model.OrderApproval;
import com.malphasos.malphasos.report.application.model.WorkOrderReportProgress;
import com.malphasos.malphasos.report.application.model.WorkOrderScheduleSheet;
import com.malphasos.malphasos.report.application.model.WorkOrderSummarySheet;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.model.ReportCatalog;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.ports.output.WorkOrderArchiveExtension;
import com.malphasos.malphasos.report.application.ports.output.WorkOrderSchedulePdfPort;
import com.malphasos.malphasos.report.application.ports.output.WorkOrderSummaryPdfPort;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderScheduleComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderSummaryComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.application.ports.output.DocumentImageStorePort;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfPort;
import com.malphasos.malphasos.report.application.model.ReportArchive;
import com.malphasos.malphasos.report.application.model.PrintableReport;
import com.malphasos.malphasos.report.application.model.ReportPdf;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.DiscardServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FillServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FinishServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.MarkReportStepCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReplaceServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordIntakeCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordVerificationCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveReferenceStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReceiptScope;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.SignReceiptCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseReferenceStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.VerificationReadingCommand;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.ReportAccessory;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderApprovalServicePort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderStandardsServicePort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.RemoveEquipmentFromWorkOrderCommand;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orquesta los reportes de servicio.
 *
 * <p>Aquí viven las <b>reglas cruzadas</b> que ni el esquema ni el agregado pueden defender. El
 * agregado solo decide con lo que el propio reporte tiene delante.
 *
 * <p><b>Desde {@code V50} un reporte es también lo que pone a su equipo en la orden</b>: no hay tabla
 * puente, y un equipo está en una orden si y solo si tiene en ella un reporte activo. Por eso aquí no se
 * abre ningún reporte —el borrador nace al añadir el equipo, en {@link ServiceReportDrafts}—, retirar un
 * borrador es sacar el equipo de la orden, y uno cerrado no se retira: se sustituye.
 *
 * <p><b>Este módulo consulta a la orden de trabajo, y es el primero que lo hace.</b> Hasta ahora
 * {@code work-order} era el módulo con más vecinos y nadie lo consultaba a él. Sigue sin haber
 * ciclos: reporte → orden → cliente, equipo y persona.
 *
 * <p><b>Para saber cómo se verifica un equipo hay que caminar cuatro eslabones</b> —unidad → modelo →
 * equipo del catálogo → tipo—, porque así es la cadena del catálogo. Se camina en
 * {@link #tipoDelEquipo(UUID)} y en un solo sitio, para que el coste esté a la vista y no repartido.
 * (Hay un segundo desde {@code V50}: {@link ServiceReportDrafts} recorre los tres primeros para copiar
 * los protocolos al abrir un borrador, y no puede depender de este servicio.)
 */
@Service
@RequiredArgsConstructor
public class ServiceReportService implements ServiceReportServicePort {

    private final ServiceReportPersistencePort serviceReportPersistencePort;
    private final WorkOrderServicePort workOrderServicePort;
    private final WorkOrderApprovalServicePort workOrderApprovalServicePort;
    private final WorkOrderStandardsServicePort workOrderStandardsServicePort;
    private final PersonCommunicationPort personCommunicationPort;
    private final ClientOwnershipPort clientOwnershipPort;
    private final ClientServicePort clientServicePort;
    /** Los contactos de hoy del cliente, que un informe cerrado imprime en lugar de los que congeló (V76). */
    private final ClientDocumentContactsPort clientDocumentContactsPort;
    private final ClientEquipmentServicePort clientEquipmentServicePort;
    private final ModelServicePort modelServicePort;
    private final EquipmentServicePort equipmentServicePort;
    private final EquipmentTypeServicePort equipmentTypeServicePort;
    private final ProtocolServicePort protocolServicePort;
    private final ReferenceStandardServicePort referenceStandardServicePort;
    private final CalibrationTemplateServicePort calibrationTemplateServicePort;
    private final Clock reloj;
    private final VerificationStandardsServicePort verificationStandardsServicePort;
    private final EventDispatcherPort eventDispatcherPort;
    private final ReportDocumentComposer reportDocumentComposer;
    private final DocumentImageStorePort documentImageStorePort;
    private final ReportPdfPort reportPdfPort;
    private final WorkOrderSummaryPdfPort workOrderSummaryPdfPort;
    private final WorkOrderSchedulePdfPort workOrderSchedulePdfPort;

    /**
     * Lo que otros módulos añaden al ZIP de una orden (2026-11-22): por campo y opcional, para que quitar el
     * último no exija tocar nada aquí. Ver {@link WorkOrderArchiveExtension}.
     */
    @Autowired(required = false)
    private List<WorkOrderArchiveExtension> extensionesDelZip = List.of();

    /** El nombre del ejecutor que convierte los PDF del ZIP de una orden: ver {@link #pdfsOfWorkOrder}. */
    public static final String CONVERSIONES_DE_PDF = "pdfConversions";

    /**
     * Dónde se convierten los PDF del ZIP de una orden (2026-12-05). Sin el bean, aquí mismo y uno tras otro,
     * que es lo que ven las pruebas que construyen el servicio a mano.
     */
    @Autowired(required = false)
    @Qualifier(CONVERSIONES_DE_PDF)
    private Executor conversiones = Runnable::run;

    /** La transacción de lectura del PDF y del ZIP, que no abarca las conversiones. Sin gestor, ninguna. */
    private TransactionOperations lectura = TransactionOperations.withoutTransaction();

    @Autowired(required = false)
    void usarTransacciones(PlatformTransactionManager gestor) {
        TransactionTemplate soloLectura = new TransactionTemplate(gestor);
        soloLectura.setReadOnly(true);
        this.lectura = soloLectura;
    }
    private final ServiceCompanyServicePort serviceCompanyServicePort;
    private final ServiceReportDrafts serviceReportDrafts;

    // ---------------------------------------------------------------------------
    // Consultas
    // ---------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<ServiceReport> findByWorkOrder(UUID idOrdenTrabajo, ReadScope alcance) {
        // Toda la comprobación es pasarle el alcance a quien es dueño de la orden.
        workOrderServicePort.findById(idOrdenTrabajo, alcance);

        return serviceReportPersistencePort.findByWorkOrder(idOrdenTrabajo);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceReport> findByEquipment(UUID idEquipoCliente, ReadScope alcance) {
        clientEquipmentServicePort.findById(idEquipoCliente, alcance);

        return serviceReportPersistencePort.findByEquipment(idEquipoCliente);
    }

    /**
     * El avance de los reportes por orden, acotado al alcance.
     *
     * <p>Con alcance restringido se pregunta al módulo de órdenes cuáles se ven y se filtra aquí: el
     * dueño del dato de a qué cliente pertenece una orden es ese módulo, no este.
     */
    @Override
    @Transactional(readOnly = true)
    public List<WorkOrderReportProgress> progressByWorkOrder(ReadScope alcance) {
        List<WorkOrderReportProgress> avance = serviceReportPersistencePort.progressByWorkOrder();

        if (alcance.coversEverything()) {
            return avance;
        }

        Set<UUID> visibles = workOrderServicePort.findAll(alcance).stream()
                .map(WorkOrder::getId)
                .collect(Collectors.toSet());

        return avance.stream().filter(fila -> visibles.contains(fila.idOrdenTrabajo())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ServiceReport findById(UUID id, ReadScope alcance) {
        ServiceReport reporte = serviceReportPersistencePort.findById(id)
                .orElseThrow(() -> new ServiceReportNotFoundException(id));

        // Esta es la única de las tres que no puede delegar del todo. Delegar significaría pedir la
        // orden CON el alcance, y entonces el error que sale es «esa orden no existe» cuando lo que
        // se pidió fue un reporte: la respuesta contaría de qué es el identificador que no se puede
        // ver. Se resuelve el dueño y se lanza el error del recurso pedido.
        if (!alcance.coversEverything()) {
            UUID idCliente = workOrderServicePort
                    .findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted())
                    .getIdCliente();

            if (!alcance.covers(idCliente)) {
                throw new ServiceReportNotFoundException(id);
            }
        }

        return reporte;
    }

    // ---------------------------------------------------------------------------
    // Sustitución
    // ---------------------------------------------------------------------------

    /**
     * Sustituye un reporte cerrado: lo retira y abre el borrador del mismo equipo en la misma orden, en un
     * solo paso (decidido por el usuario el 2026-10-28, con {@code V50}).
     *
     * <p>En un solo paso porque sin la tabla puente el equipo está en la orden por su reporte: retirar y
     * abrir en dos llamadas lo dejaría fuera de la orden entre una y otra. Es la única forma de corregir un
     * reporte cerrado, como desde {@code V14}: al cerrarse, la línea del sustituto reemplaza a la del
     * sustituido en la hoja de vida.
     *
     * <p><b>Se puede con la orden ya ejecutada</b>, también decidido ese día: en este negocio se corrige
     * después. El documento de la orden no cambia —dice el número del reporte que había al ejecutarla—, y
     * su ficha avisa de que ese equipo se sustituyó después.
     *
     * <p><b>Y retira la aprobación de la orden</b>, si la tenía (V54, 2026-11-01): el supervisor aprobó un
     * documento que ya no es el mismo, y la orden vuelve a estar por aprobar.
     *
     * <p>Bloquea primero los reportes de la orden, como la firma del recibido (ronda 1 de revisión, 2026-12-15):
     * sin eso, una firma de la orden que leyó este reporte antes de retirarlo lo guardaría activo otra vez.
     *
     * @return el borrador nuevo
     */
    @Override
    @Transactional
    public ServiceReport replace(ReplaceServiceReportCommand command) {
        // Antes de leer: una firma de la orden a la vez no puede volver a guardar este reporte como activo.
        serviceReportPersistencePort.lockWorkOrderOf(command.id());
        ServiceReport cerrado = findById(command.id(), ReadScope.unrestricted());

        if (!cerrado.isEstadoActivo()) {
            throw new IllegalStateException("El reporte " + cerrado.numero() + " ya esta retirado");
        }
        if (cerrado.getEstado() != ReportState.FINALIZADO) {
            throw new IllegalStateException("El reporte " + cerrado.numero() + " esta en borrador: se corrige"
                    + " escribiendo en el, no sustituyendolo");
        }

        WorkOrder orden = workOrderServicePort.findById(cerrado.getIdOrdenTrabajo(), ReadScope.unrestricted());
        if (!orden.isEstadoActivo()) {
            throw new IllegalStateException("No se sustituye un reporte de una orden cancelada: " + orden.getId());
        }

        cerrado.deactivate();
        // El adaptador vuelca la retirada antes de insertar el borrador: si no, el índice único parcial vería
        // por un instante dos reportes activos del mismo equipo en la misma orden.
        persistAndPublish(cerrado);
        workOrderApprovalServicePort.withdraw(orden.getId());

        // El borrador nuevo recibe lo que la orden lleva hoy para su tipo, como cualquier borrador (V60).
        return serviceReportDrafts.open(orden.getId(), orden.getTipoServicio(), cerrado.getIdEquipoCliente(),
                workOrderStandardsServicePort.standardsForEquipment(orden.getId(), cerrado.getIdEquipoCliente()));
    }

    // ---------------------------------------------------------------------------
    // Contenido
    // ---------------------------------------------------------------------------

    @Override
    @Transactional
    public ServiceReport fill(FillServiceReportCommand command) {
        ServiceReport reporte = paraEscribir(command.id());

        reporte.fill(
                command.fallaReportada(),
                command.diagnostico(),
                command.procedimientos(),
                command.observaciones(),
                command.causa(),
                command.repuestos(),
                command.resultado());

        return persistAndPublish(reporte);
    }

    /**
     * Registra las lecturas, después de comprobarlas contra la configuración del tipo de equipo.
     *
     * <p>Es la regla que justifica el módulo de reportes hablando con el de equipos: el tipo declara
     * <b>cómo</b> se verifica —modalidad, puntos y cuántas lecturas por punto— y aquí se comprueba que
     * lo registrado encaje. Sin esto cabría un reporte con lecturas en un punto que ese tipo nunca
     * declaró, o con veinte lecturas donde el tipo pide tres.
     *
     * <p>La unidad no se acepta del llamante cuando hay punto: se copia del punto. Ver
     * {@link VerificationReadingCommand}.
     */
    @Override
    @Transactional
    public ServiceReport recordVerification(RecordVerificationCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        EquipmentType tipo = tipoDelEquipo(reporte.getIdEquipoCliente());
        exigirSinCalibracion(reporte, tipo::getId, "registrar lecturas de verificación");

        reporte.recordVerification(traducirLecturas(tipo, command.lecturas()));

        return persistAndPublish(reporte);
    }

    /**
     * Registra cómo llegó el equipo (V31). No consulta otros módulos: las dos verificaciones al ingreso
     * son fijas y los accesorios, una lista libre del propio reporte.
     */
    @Override
    @Transactional
    public ServiceReport recordIntake(RecordIntakeCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        List<RecordIntakeCommand.Accessory> pedidos =
                command.accesorios() == null ? List.of() : command.accesorios();

        reporte.recordIntake(
                new IntakeCheck(command.fisico(), command.observacionFisico()),
                new IntakeCheck(command.operativo(), command.observacionOperativo()),
                IntStream.range(0, pedidos.size())
                        .mapToObj(i -> ReportAccessory.of(i + 1, pedidos.get(i).nombre(),
                                pedidos.get(i).conforme(), pedidos.get(i).observacion()))
                        .toList());

        return persistAndPublish(reporte);
    }

    /** Cuántos reportes se firman, como mucho, de una vez: más que los de cualquier orden real. */
    static final int MAXIMO_REPORTES_POR_FIRMA = 500;

    /**
     * Quien recibe firma el recibido (V39, RF-18). La imagen se guarda una vez, por su huella, y cada
     * reporte firmado apunta a ella.
     *
     * <p><b>Solo se firma lo cerrado</b> (2026-12-15, decidido por el usuario): la firma se da en la ficha
     * de la orden después del cierre. Un borrador pedido lo rechaza el propio reporte.
     *
     * <p><b>Con un alcance mayor, RF-21</b>: la misma firma, con el mismo nombre, en <b>exactamente los reportes
     * que la pantalla enseñó</b> ({@code idsReportes}, ronda 1 de revisión): en una orden ejecutada la ficha
     * agrupa por el área congelada, y un equipo trasladado después ya no está en el área de hoy, de modo que el
     * servidor no puede volver a deducir la lista. <b>Es todo o nada</b>, y se comprueba antes de guardar nada:
     * <ul>
     *   <li>en el alcance no queda ningún reporte activo sin cerrar —en {@code ORDEN}, en toda la orden; en
     *       {@code AREA}, ninguno cuyo equipo esté hoy en el área de alguno de la lista—; si queda, 409 diciendo
     *       cuántos faltan;
     *   <li>cada uno de la lista es de la orden del pedido, activo, cerrado y sin firma, y en {@code ORDEN} son
     *       todos los que faltan por firmar; si no, 409: la lista cambió desde que la pantalla la pintó.
     * </ul>
     *
     * <p><b>Dos firmas a la vez no se pisan</b>: antes de leer nada se bloquean las filas de los reportes de la
     * orden. La segunda espera, lee lo que dejó la primera y responde 409.
     */
    @Override
    @Transactional
    public List<ServiceReport> signReceipt(SignReceiptCommand command) {
        List<UUID> pedidos = listaPedida(command);
        serviceReportPersistencePort.lockWorkOrderOf(command.id());

        ServiceReport pedido = paraEscribir(command.id());
        UUID idPersona = command.idPersonaRecibe();
        if (idPersona != null && Stream.of(command.nombre(), command.cedula(), command.cargo())
                .anyMatch(texto -> texto != null && !texto.isBlank())) {
            throw new IllegalArgumentException(
                    "Quien recibe es una persona registrada o un nombre escrito, no las dos cosas");
        }
        Handover recibe = idPersona == null ? new Handover(command.nombre(), command.cedula(), command.cargo()) : null;
        if (idPersona != null) {
            exigirSupervisorDelCliente(idPersona, pedido);
        }
        DocumentImage firma = DocumentImage.firma(command.firma());
        // La hora de la firma es la de la empresa, como la del cierre: el informe la imprime.
        LocalDateTime ahora = LocalDateTime.now(reloj);

        List<ServiceReport> aFirmar = new ArrayList<>();
        aFirmar.add(pedido);
        if (command.alcance() != ReceiptScope.REPORTE) {
            aFirmar = losDeLaLista(pedido, pedidos, command.alcance());
        }

        // Primero el pedido, que es el que puede fallar: así no se guarda la imagen de una firma rechazada.
        firmar(pedido, recibe, idPersona, firma.huella(), ahora);
        documentImageStorePort.store(firma);

        List<ServiceReport> firmados = new ArrayList<>();
        firmados.add(persistAndPublish(pedido));
        for (ServiceReport otro : aFirmar.subList(1, aFirmar.size())) {
            firmar(otro, recibe, idPersona, firma.huella(), ahora);
            firmados.add(persistAndPublish(otro));
        }

        return firmados;
    }

    /**
     * La lista de reportes que pide la firma, comprobada en su forma —sin mirar la base—: con {@code AREA} u
     * {@code ORDEN} es obligatoria, trae el reporte de la ruta, no repite ninguno y no pasa de
     * {@value #MAXIMO_REPORTES_POR_FIRMA}; con {@code REPORTE} es nula o solo el de la ruta. Lo que falla es un
     * 400: la petición está mal hecha, no ha cambiado nada en la base.
     */
    private static List<UUID> listaPedida(SignReceiptCommand command) {
        List<UUID> ids = command.idsReportes();
        if (command.alcance() == ReceiptScope.REPORTE) {
            if (ids != null && !ids.equals(List.of(command.id()))) {
                throw new IllegalArgumentException(
                        "Con alcance REPORTE solo se firma el reporte de la ruta: la lista sobra o es solo ese");
            }
            return List.of(command.id());
        }

        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Con alcance " + command.alcance()
                    + " hay que decir que reportes se firman: los que la pantalla ensena");
        }
        if (ids.size() > MAXIMO_REPORTES_POR_FIRMA) {
            throw new IllegalArgumentException(
                    "No se firman mas de " + MAXIMO_REPORTES_POR_FIRMA + " reportes de una vez");
        }
        if (ids.contains(null) || Set.copyOf(ids).size() != ids.size()) {
            throw new IllegalArgumentException("La lista de reportes no puede repetir ninguno ni traer uno vacio");
        }
        if (!ids.contains(command.id())) {
            throw new IllegalArgumentException("La lista de reportes tiene que traer el de la ruta");
        }

        return ids;
    }

    /**
     * Los reportes de la lista, el pedido primero, después de comprobar que el alcance está cerrado y que la
     * lista es la que la base dice hoy. Todo antes de firmar ninguno.
     */
    private List<ServiceReport> losDeLaLista(ServiceReport pedido, List<UUID> ids, ReceiptScope alcance) {
        Map<UUID, ServiceReport> activos = new HashMap<>();
        serviceReportPersistencePort.findByWorkOrder(pedido.getIdOrdenTrabajo()).stream()
                .filter(ServiceReport::isEstadoActivo)
                .forEach(reporte -> activos.put(reporte.getId(), reporte));
        // El pedido, como lo leyó paraEscribir: es el que se firma y se guarda.
        if (activos.containsKey(pedido.getId())) {
            activos.put(pedido.getId(), pedido);
        }

        Set<UUID> equiposDelAlcance = alcance == ReceiptScope.AREA
                ? equiposDeLasAreasDe(ids.stream().filter(activos::containsKey)
                        .map(id -> activos.get(id).getIdEquipoCliente()).toList())
                : null;
        exigirTodoCerrado(activos.values().stream()
                .filter(reporte -> equiposDelAlcance == null || equiposDelAlcance.contains(reporte.getIdEquipoCliente()))
                .toList(), alcance);

        List<ServiceReport> deLaLista = new ArrayList<>();
        for (UUID id : ids) {
            ServiceReport reporte = activos.get(id);
            if (reporte == null || reporte.getEstado() != ReportState.FINALIZADO || reporte.firmadoPorQuienRecibe()) {
                throw listaCambiada();
            }
            deLaLista.add(reporte);
        }
        if (alcance == ReceiptScope.ORDEN && activos.values().stream()
                .filter(reporte -> !reporte.firmadoPorQuienRecibe())
                .count() != ids.size()) {
            throw listaCambiada();
        }

        deLaLista.remove(pedido);
        deLaLista.addFirst(pedido);
        return deLaLista;
    }

    private static IllegalStateException listaCambiada() {
        return new IllegalStateException("La lista de reportes cambio desde que se abrio la ventana: alguno ya"
                + " esta firmado, retirado o no es de esta orden. Recargue la orden y vuelva a firmar");
    }

    /**
     * Un área o una orden se firma cuando todos sus reportes activos están cerrados (2026-12-15). El pedido
     * está entre ellos y cuenta como los demás: si es un borrador, también falta. Dice cuántos faltan.
     */
    private static void exigirTodoCerrado(List<ServiceReport> delAlcance, ReceiptScope alcance) {
        long abiertos = delAlcance.stream().filter(otro -> otro.getEstado() != ReportState.FINALIZADO).count();
        if (abiertos == 0) {
            return;
        }

        String donde = alcance == ReceiptScope.AREA ? "el area" : "la orden";
        throw new IllegalStateException((abiertos == 1
                ? "Falta 1 reporte por cerrar en " + donde
                : "Faltan " + abiertos + " reportes por cerrar en " + donde)
                + ": solo se firma el recibido cuando estan todos cerrados");
    }

    private static void firmar(
            ServiceReport reporte, Handover recibe, UUID idPersona, String huella, LocalDateTime cuando) {
        if (idPersona == null) {
            reporte.signReceipt(recibe, huella, cuando);
        } else {
            reporte.signReceiptAs(idPersona, huella, cuando);
        }
    }

    /**
     * Quien recibe como persona registrada es un supervisor activo del cliente de la orden (V55): es el caso
     * del supervisor que recibe y aprueba a la vez, como el doctor de un consultorio. A cualquier otra
     * persona se la escribe por su nombre.
     */
    private void exigirSupervisorDelCliente(UUID idPersona, ServiceReport reporte) {
        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());
        PersonCommunicationResponse persona = personCommunicationPort.findById(idPersona);
        boolean supervisa = persona.estadoActivo()
                && persona.tipoPersona() == PersonType.SUPERVISOR
                && clientOwnershipPort.clientsSupervisedBy(idPersona).contains(orden.getIdCliente());

        if (!supervisa) {
            throw new ReceiverNotSupervisorException(idPersona);
        }
    }

    /**
     * Quien recibió, para pintarlo: lo escrito en el reporte, o la ficha de la persona registrada que firmó
     * (V55) —su nombre, su cédula y el cargo con que supervisa al cliente de la orden—. No se copia nada al
     * reporte: se lee cada vez, como la firma.
     */
    private Handover quienRecibe(ServiceReport reporte) {
        if (reporte.getIdRecibe() == null) {
            return reporte.getRecibe();
        }

        PersonCommunicationResponse persona = personCommunicationPort.findById(reporte.getIdRecibe());
        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());

        return new Handover(persona.nombreCompleto(), persona.cedula(),
                cargoDe(orden.getIdCliente(), persona.identificador()));
    }

    /**
     * El cargo con que una persona supervisa a un cliente, o nulo si no lo tiene o ya no lo supervisa.
     *
     * <p>Se elige al supervisor antes de leer su cargo, y no al revés: el cargo es opcional, y
     * {@code findFirst()} sobre un elemento nulo lanza. Así respondían 500 el informe y su PDF en cuanto
     * aprobaba un supervisor sin cargo (2026-11-02).
     */
    private String cargoDe(UUID idCliente, UUID idPersona) {
        return clientServicePort.findById(idCliente, ReadScope.unrestricted()).getSupervisores().stream()
                .filter(supervisor -> supervisor.idPersona().equals(idPersona))
                .findFirst()
                .map(ClientSupervisor::cargo)
                .orElse(null);
    }

    /**
     * La aprobación vigente de la orden, para imprimirla (V54): quién, con qué cargo, su firma y el día. Se lee
     * cada vez, como la firma de quien recibe, porque llega después de que todo lo demás se congeló.
     */
    private OrderApproval aprobacionDe(UUID idOrden) {
        return workOrderApprovalServicePort.findActive(idOrden, ReadScope.unrestricted())
                .map(aprobacion -> {
                    WorkOrder orden = workOrderServicePort.findById(idOrden, ReadScope.unrestricted());
                    PersonCommunicationResponse persona = personCommunicationPort.findById(aprobacion.getIdSupervisor());

                    return new OrderApproval(persona.nombreCompleto(),
                            cargoDe(orden.getIdCliente(), aprobacion.getIdSupervisor()),
                            imagen(aprobacion.getHuellaFirma()), aprobacion.getAprobada().toLocalDate());
                })
                .orElse(null);
    }

    /**
     * Los equipos que están hoy en el área de uno, en una consulta. Sin restricción, como
     * {@link #tipoDelEquipo(UUID)}: quien llega aquí ya pasó por la comprobación del reporte pedido, y la
     * lista solo filtra reportes de esa misma orden.
     */
    /**
     * Los equipos que están hoy en el área de alguno de estos: las áreas se leen de cada equipo hoy, no de la
     * orden congelada, porque lo que tiene que estar cerrado es lo que está hoy ahí.
     */
    private Set<UUID> equiposDeLasAreasDe(List<UUID> idsEquipos) {
        Set<UUID> areas = idsEquipos.stream()
                .map(id -> clientEquipmentServicePort.findById(id, ReadScope.unrestricted()).getIdAreaServicio())
                .collect(Collectors.toSet());

        return areas.stream()
                .flatMap(area -> clientEquipmentServicePort.findByServiceArea(area, ReadScope.unrestricted()).stream())
                .map(ClientEquipment::getId)
                .collect(Collectors.toSet());
    }

    /**
     * Pone un patrón en una verificación del reporte, copiando lo que el catálogo dice hoy de él, ficha
     * incluida (V30). La verificación tiene que ser una activa del tipo de este equipo: es lo mismo que
     * se exige a las lecturas, y por el mismo camino.
     *
     * <p>Uno retirado no se puede elegir: dejó de usarse. Uno vencido sí, a propósito —se rechaza al
     * cerrar, contra el día del cierre—, porque elegirlo no certifica nada todavía, y el ingeniero puede
     * tenerlo delante con el certificado renovado en papel y aún sin cargar.
     *
     * <p><b>Y tiene que ser uno de los que el catálogo admite para esa verificación</b> (V60, 2026-11-19):
     * con qué se mide cada verificación de un tipo lo dice Catálogo › Tipos › «Patrones», y el ingeniero
     * ya no escoge entre todos. Una verificación sin ninguno declarado no admite ninguno: se declara en el
     * catálogo, no se improvisa en el reporte. Solo vale al poner: los que un borrador ya tenía se quedan.
     */
    @Override
    @Transactional
    public ServiceReport useReferenceStandard(UseReferenceStandardCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        EquipmentType tipo = tipoDelEquipo(reporte.getIdEquipoCliente());
        exigirSinCalibracion(reporte, tipo::getId, "elegir un patrón de verificación");
        TypeVerification verificacion = requireActiveVerification(tipo, command.idVerificacion());
        ReferenceStandard patron = referenceStandardServicePort.findById(command.idEquipoPatron());

        if (!patron.isEstadoActivo()) {
            throw new IllegalArgumentException("El patron " + patron.getNombre() + " (" + patron.getSerie()
                    + ") esta retirado: no se pueden tomar lecturas con el");
        }

        boolean admitido = verificationStandardsServicePort.standardsOf(tipo.getId()).stream()
                .anyMatch(declarados -> declarados.getIdVerificacion().equals(verificacion.id())
                        && declarados.admite(patron.getId()));

        if (!admitido) {
            throw new IllegalArgumentException("El patron " + patron.getNombre() + " (" + patron.getSerie()
                    + ") no es de los que el catalogo admite para la verificacion de "
                    + verificacion.magnitud().nombre() + " de " + tipo.getNombre()
                    + ": hay que declararlo antes en los patrones del tipo, en el catalogo");
        }

        reporte.useReferenceStandard(command.idVerificacion(), patron.getId());

        return persistAndPublish(reporte);
    }

    /**
     * Quita un patrón de una verificación. No consulta el tipo ni el catálogo: quitar lo que no está no
     * hace nada, y lo que está ya pasó por esas comprobaciones al ponerlo.
     */
    @Override
    @Transactional
    public ServiceReport removeReferenceStandard(RemoveReferenceStandardCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        exigirSinCalibracion(reporte, () -> tipoDelEquipo(reporte.getIdEquipoCliente()).getId(),
                "quitar un patrón de verificación");
        reporte.removeReferenceStandard(command.idVerificacion(), command.idEquipoPatron());

        return persistAndPublish(reporte);
    }

    @Override
    @Transactional
    public ServiceReport markStep(MarkReportStepCommand command) {
        ServiceReport reporte = paraEscribir(command.id());
        reporte.markStep(command.idProtocolo(), command.estado(), command.nota());

        return persistAndPublish(reporte);
    }

    // ---------------------------------------------------------------------------
    // Cierre
    // ---------------------------------------------------------------------------

    /**
     * Cierra el reporte tras comprobar que la verificación está completa.
     *
     * <p>El agregado ya exige procedimientos y resultado. Lo que se añade aquí es lo que solo se
     * sabe preguntando al tipo de equipo: si ese tipo se verifica, el reporte no se cierra con la
     * tabla a medias, porque un certificado con dos de las tres lecturas no vale para nada.
     */
    @Override
    @Transactional
    public ServiceReport finish(FinishServiceReportCommand command) {
        ServiceReport reporte = paraEscribir(command.id());

        // El momento del cierre es el del reloj de la aplicacion: el dia contra el que se juzgan los certificados es el
        // de la zona de la empresa, el mismo en la comprobacion de lo que falta y en la del agregado.
        LocalDateTime ahora = LocalDateTime.now(reloj);

        // Una calibracion se cierra por sus propias reglas: sus lecturas son las de la plantilla, no las de las
        // verificaciones del tipo, que aunque el tipo se verifique el reporte no lleva.
        boolean deCalibracion =
                plantillaDeCalibracion(reporte, () -> tipoDelEquipo(reporte.getIdEquipoCliente()).getId()).isPresent();
        if (!deCalibracion) {
            requireCompleteVerification(reporte);
            requireStandardsForReadings(reporte);
        }

        // La de una calibracion se comprueba sobre el documento que se congela y su lectura, antes de guardar ninguna
        // imagen: lo que se comprobo es lo que se firma.
        ACongelar aCongelar = componer(reporte, ahora.toLocalDate());
        if (deCalibracion) {
            requireCompleteCalibration(aCongelar);
        }

        // Un correctivo exigia ademas la falla y el diagnostico desde el 2026-10-14; desde el 2026-10-27
        // no, pedido por el usuario, y el cierre es el mismo para los dos tipos de servicio.
        reporte.finish(congelar(aCongelar), ahora);

        return persistAndPublish(reporte);
    }

    /**
     * Lo que el reporte dice de sus pasos, verificaciones y patrones y no guarda (V51): de su documento si
     * está cerrado, del catálogo de hoy si es borrador. Sin restricción: se pide de un reporte que ya pasó
     * por su lectura acotada.
     */
    @Override
    @Transactional(readOnly = true)
    public ReportCatalog catalogOf(ServiceReport reporte) {
        return catalogsOf(List.of(reporte)).getFirst();
    }

    /**
     * Sin fotografiar la plantilla de calibración de ningún borrador, porque la respuesta solo dice si lo es; y con lo
     * que se repite entre reportes consultado una vez (2026-12-10). Una lista de cuarenta reportes de una orden leía
     * cuarenta veces la orden para saber su tipo de servicio, y cuarenta la plantilla del tipo con el símbolo de
     * cada unidad: una unidad que faltaba dejaba la lista entera en un 404.
     */
    @Override
    @Transactional(readOnly = true)
    public List<ReportCatalog> catalogsOf(List<ServiceReport> reportes) {
        Map<UUID, EquipmentType> tiposDeEquipo = new HashMap<>();
        Map<UUID, ServiceType> tiposDeServicio = new HashMap<>();
        Map<UUID, CalibrationTemplate> plantillas = new HashMap<>();

        return reportes.stream().map(reporte -> {
            if (reporte.getDocumento() != null) {
                return ReportCatalog.of(reporte.getDocumento());
            }
            EquipmentType tipo = tiposDeEquipo.computeIfAbsent(reporte.getIdEquipoCliente(), this::tipoDelEquipo);

            return reportDocumentComposer.catalogWithoutSnapshot(reporte, tipo,
                    () -> tiposDeServicio.computeIfAbsent(reporte.getIdOrdenTrabajo(), idOrden -> workOrderServicePort
                            .findById(idOrden, ReadScope.unrestricted()).getTipoServicio()),
                    () -> plantillas.computeIfAbsent(tipo.getId(), calibrationTemplateServicePort::templateOf));
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ReportDocumentView document(UUID id, ReadScope alcance) {
        return documentOf(findById(id, alcance), new ContactosDeHoy());
    }

    private ReportDocumentView documentOf(ServiceReport reporte, ContactosDeHoy contactos) {
        if (reporte.getDocumento() != null) {
            ReportDocument documento = conContactosDeHoy(reporte, contactos);

            return new ReportDocumentView(reporte, documento,
                    imagen(documento.empresa() == null ? null : documento.empresa().huellaDelLogo()),
                    imagen(documento.huellaFirmaIngeniero()), firmaRecibe(reporte), true, quienRecibe(reporte),
                    aprobacionDe(reporte.getIdOrdenTrabajo()));
        }

        // Un borrador, en vivo y sin guardar nada: desde V51 todo reporte cerrado tiene su documento.
        ReportDocumentComposer.Composed compuesto =
                reportDocumentComposer.compose(reporte, tipoDelEquipo(reporte.getIdEquipoCliente()));

        return new ReportDocumentView(
                reporte, compuesto.documento(), compuesto.logo(), compuesto.firmaIngeniero(), firmaRecibe(reporte),
                false, quienRecibe(reporte), aprobacionDe(reporte.getIdOrdenTrabajo()));
    }

    /**
     * El documento congelado de un informe cerrado, con los teléfonos y correos que su cliente tiene escogidos hoy
     * (V76): decidido por el usuario el 2026-12-17, también los cerrados siguen la regla al imprimirse. Es una copia:
     * el reporte conserva su documento, que no se guarda ni se reescribe, y lo demás de él sigue congelado. Si el
     * cliente no aparece, lo congelado.
     *
     * <p>El PDF guardado de un cerrado no se queda con los contactos de antes: su huella es la del HTML compuesto
     * ({@code StoredReportPdfAdapter}), y el HTML cambia con ellos.
     */
    private ReportDocument conContactosDeHoy(ServiceReport reporte, ContactosDeHoy contactos) {
        ReportDocument congelado = reporte.getDocumento();

        return contactos.deLaOrden(reporte.getIdOrdenTrabajo())
                .map(hoy -> congelado.conCliente(congelado.cliente().conContactos(hoy.telefonos(), hoy.correos())))
                .orElse(congelado);
    }

    /**
     * Los contactos de hoy de los clientes que una llamada imprime, leídos una vez por orden y por cliente (V76): el
     * ZIP de una orden con cuarenta informes cerrados leía cuarenta veces la orden y el cliente entero. Vive lo que la
     * llamada; una nueva vuelve a leer, porque la elección puede haber cambiado.
     */
    private final class ContactosDeHoy {

        private final Map<UUID, UUID> clientePorOrden = new HashMap<>();
        private final Map<UUID, Optional<ClientDocumentContactsPort.DocumentContactsOf>> porCliente =
                new HashMap<>();

        /** Una orden que quien llama ya tiene: su cliente no se vuelve a preguntar. */
        ContactosDeHoy conLaOrden(WorkOrder orden) {
            clientePorOrden.put(orden.getId(), orden.getIdCliente());
            return this;
        }

        Optional<ClientDocumentContactsPort.DocumentContactsOf> deLaOrden(UUID idOrden) {
            UUID idCliente = clientePorOrden.computeIfAbsent(idOrden,
                    id -> workOrderServicePort.findById(id, ReadScope.unrestricted()).getIdCliente());

            return porCliente.computeIfAbsent(idCliente, clientDocumentContactsPort::contactsOf);
        }
    }

    /** La firma de quien recibe no se congela al cerrar: se lee del reporte, que la guarda desde que firma. */
    private DocumentImage firmaRecibe(ServiceReport reporte) {
        return reporte.getFirmaRecibe() == null ? null : imagen(reporte.getFirmaRecibe().huella());
    }

    /**
     * El mismo informe que {@link #document}, en PDF: la hoja la compone el servidor y la convierte el puerto.
     *
     * <p><b>Sin transacción propia, a propósito</b> (2026-12-11), como el ZIP de {@link #pdfsOfWorkOrder} y la hoja
     * de vida: se lee y se compone en una transacción de solo lectura que se cierra, y se convierte fuera. Desde que
     * cada conversión espera turno en el conversor —hasta dos minutos—, convertir dentro tenía una conexión de la
     * base ocupada todo ese rato, y con diez en el pool bastaban diez descargas lentas para dejar sin ninguna al
     * resto de la aplicación. Lo mismo vale para el PDF que se guarda al cerrar, que pasa por aquí.
     */
    @Override
    public ReportPdf pdf(UUID id, ReadScope alcance) {
        Supplier<ReportPdf> porConvertir =
                lectura.execute(estado -> porConvertir(findById(id, alcance), new ContactosDeHoy()));

        return porConvertir.get();
    }

    /** Un informe compuesto y con su nombre: el de calibración o el técnico, sin convertir todavía. */
    private record InformeImprimible(String nombre, PrintableReport hoja) {}

    /**
     * Qué informe se imprime de un reporte (2026-12-11, decidido por el usuario): el de calibración reemplaza al
     * técnico en todo reporte cuyo documento lleva la plantilla de calibración —uno cerrado, la que congeló; un
     * borrador, la de hoy—, y un reporte tiene un solo PDF. Lo que la calibración dice sale de
     * {@link CalibrationSource}: lo congelado al cerrar, o lo calculado hoy en un borrador. Es el único sitio que lo
     * decide, para el PDF suelto y para el ZIP.
     */
    private InformeImprimible imprimible(ServiceReport reporte, ContactosDeHoy contactos) {
        ReportDocumentView vista = documentOf(reporte, contactos);
        String numero = vista.reporte().numero();
        CalibrationSnapshot calibracion = vista.documento().calibracion();
        if (calibracion == null) {
            return new InformeImprimible("informe-" + numero + ".pdf", ReportSheetComposer.compose(vista));
        }

        // La plantilla de hoy de un borrador es la que su documento en vivo ya fotografió; la resolución anterior
        // solo se sugiere en pantalla, y el papel no la imprime.
        CalibrationSource.Outcome resultados =
                CalibrationSource.of(reporte, () -> calibracion, plantilla -> Map.of(), LocalDate.now(reloj));

        return new InformeImprimible("informe-calibracion-" + numero + ".pdf",
                CalibrationSheetComposer.compose(vista, resultados));
    }

    /**
     * Los informes de una orden, uno por reporte activo y por orden de número, y delante el resumen de la
     * orden y su cronograma (2026-10-31). Solo cuando están todos cerrados: un borrador sale marcado como
     * tal, y lo que se descarga junto es lo que se entrega. El cronograma, solo si la orden tiene
     * periodicidad: sin ella no hay próximo mantenimiento.
     *
     * <p>Se comprueba antes de convertir ninguno, porque cada conversión es una llamada al conversor.
     *
     * <p><b>Las conversiones van en paralelo y fuera de la transacción</b> (2026-12-05). Eran una tras otra
     * —dos por informe, unos 0,4 s cada informe—, y la transacción seguía abierta mientras tanto, con su
     * conexión. Ahora se lee y se compone todo en una transacción de solo lectura, que se cierra, y las hojas
     * se convierten en {@link #conversiones}: un ejecutor común a todas las descargas, para que dos ZIP a la
     * vez no pidan a Gotenberg más de lo que da. El ZIP conserva su orden, y si una conversión falla se
     * cancelan las que no han empezado y sale el mismo error que antes.
     */
    @Override
    public ReportArchive pdfsOfWorkOrder(UUID idOrdenTrabajo, ReadScope alcance) {
        ArchivoPorConvertir porConvertir = lectura.execute(estado -> componerArchivo(idOrdenTrabajo, alcance));

        return new ReportArchive(porConvertir.nombre(), convertir(porConvertir.archivos()));
    }

    /** El ZIP de una orden con sus hojas compuestas y sin convertir: cada archivo, por hacer. */
    private record ArchivoPorConvertir(String nombre, List<Supplier<ReportPdf>> archivos) {}

    private ArchivoPorConvertir componerArchivo(UUID idOrdenTrabajo, ReadScope alcance) {
        WorkOrder orden = workOrderServicePort.findById(idOrdenTrabajo, alcance);
        List<ServiceReport> cerrados = cerradosDe(orden);
        WorkOrderDocument documento = workOrderServicePort.documentOf(orden);

        List<Supplier<ReportPdf>> archivos = new ArrayList<>();
        WorkOrderSummarySheet resumen = resumenDe(orden, documento, cerrados);
        archivos.add(() -> new ReportPdf("orden-" + orden.numero() + ".pdf", workOrderSummaryPdfPort.render(resumen)));
        extensionesDelZip.forEach(extension -> archivos.add(() -> extension.fileFor(resumen)));
        if (WorkOrderScheduleComposer.applies(documento)) {
            archivos.add(cronogramaDe(orden, documento, cerrados));
        }
        // Todos los informes de la orden son del mismo cliente: sus contactos se leen una vez.
        ContactosDeHoy contactos = new ContactosDeHoy().conLaOrden(orden);
        cerrados.forEach(reporte -> archivos.add(porConvertir(reporte, contactos)));

        return new ArchivoPorConvertir("informes-orden-" + orden.numero() + ".zip", archivos);
    }

    /** Lanza todas las conversiones y las recoge en su orden. */
    private List<ReportPdf> convertir(List<Supplier<ReportPdf>> archivos) {
        List<CompletableFuture<ReportPdf>> enCurso = archivos.stream()
                .map(archivo -> CompletableFuture.supplyAsync(archivo, conversiones))
                .toList();

        try {
            return enCurso.stream().map(CompletableFuture::join).toList();
        } catch (CompletionException | CancellationException fallo) {
            // Las que no han empezado no empiezan: el ZIP ya no se va a entregar.
            enCurso.forEach(conversion -> conversion.cancel(false));
            if (fallo.getCause() instanceof RuntimeException causa) {
                throw causa;
            }
            throw fallo;
        }
    }

    /** Un informe, suelto o del ZIP: compuesto ya, convertido cuando se pida. */
    private Supplier<ReportPdf> porConvertir(ServiceReport reporte, ContactosDeHoy contactos) {
        InformeImprimible informe = imprimible(reporte, contactos);

        return () -> new ReportPdf(informe.nombre(), reportPdfPort.render(informe.hoja()));
    }

    /** Los reportes activos de una orden por número, si los hay y están todos cerrados. */
    private List<ServiceReport> cerradosDe(WorkOrder orden) {
        List<ServiceReport> activos = serviceReportPersistencePort.findByWorkOrder(orden.getId()).stream()
                .filter(ServiceReport::isEstadoActivo)
                .sorted(java.util.Comparator.comparing(ServiceReport::numero))
                .toList();

        if (activos.isEmpty()) {
            throw new IllegalStateException("La orden " + orden.numero() + " no tiene reportes que descargar");
        }
        long abiertos = activos.stream().filter(reporte -> reporte.getEstado() != ReportState.FINALIZADO).count();
        if (abiertos > 0) {
            throw new IllegalStateException("La orden " + orden.numero() + " tiene " + abiertos
                    + " reporte(s) sin cerrar: los informes se descargan juntos cuando estan todos cerrados");
        }

        return activos;
    }

    /** La empresa se lee hoy, como el membrete de un borrador: el resumen no se congela, se compone. */
    private WorkOrderSummarySheet resumenDe(WorkOrder orden, WorkOrderDocument documento, List<ServiceReport> cerrados) {
        Optional<ServiceCompany> empresa = serviceCompanyServicePort.find();

        return WorkOrderSummaryComposer.compose(orden.getId(), documento, cerrados,
                empresa.map(e -> e.getDatos().nombre()).orElse(null), logoDe(empresa), this::quienRecibe,
                aprobacionDe(orden.getId()));
    }

    /** Como el resumen: la empresa de hoy. Lanza si la orden no tiene periodicidad. */
    private Supplier<ReportPdf> cronogramaDe(WorkOrder orden, WorkOrderDocument documento, List<ServiceReport> cerrados) {
        Optional<ServiceCompany> empresa = serviceCompanyServicePort.find();
        WorkOrderScheduleSheet hoja = WorkOrderScheduleComposer.compose(orden.getId(), documento, cerrados,
                empresa.map(e -> e.getDatos().nombre()).orElse(null), logoDe(empresa), aprobacionDe(orden.getId()));

        return () -> new ReportPdf("cronograma-orden-" + orden.numero() + ".pdf", workOrderSchedulePdfPort.render(hoja));
    }

    private static DocumentImage logoDe(Optional<ServiceCompany> empresa) {
        return empresa.flatMap(ServiceCompany::logo)
                .map(imagen -> new DocumentImage(imagen.contenido(), imagen.tipo()))
                .orElse(null);
    }

    @Override
    @Transactional
    public int freezeClosedWithoutDocument() {
        List<ServiceReport> pendientes = serviceReportPersistencePort.findFinishedWithoutDocument();
        for (ServiceReport reporte : pendientes) {
            // El dia del cierre, no el de hoy: es contra el que se juzgaron sus patrones.
            reporte.freezeLate(congelar(componer(reporte, reporte.diaDelCierre(LocalDate.now(reloj)))));
            serviceReportPersistencePort.save(reporte);
        }

        return pendientes.size();
    }

    /**
     * Lo que un cierre va a congelar: el documento compuesto ahora, con sus imágenes, y lo que la calibración calcula
     * contra la plantilla que ese mismo documento congela, si la lleva.
     */
    private record ACongelar(ReportDocumentComposer.Composed compuesto, Optional<CalibrationEvaluation> calculada) {

        ReportDocument documento() {
            return compuesto.documento();
        }
    }

    /**
     * Compone el documento de ahora y calcula su calibración, sin guardar nada. Lo que se comprueba completo y lo que
     * se congela es <b>una sola lectura</b>, la de la plantilla que el propio documento congela: lo que se comprobó es
     * lo que se firmó, por construcción y no porque dos fotografías de la misma plantilla coincidan.
     *
     * @param diaDelCierre el día contra el que se juzgan los certificados de los patrones de la calibración
     */
    private ACongelar componer(ServiceReport reporte, LocalDate diaDelCierre) {
        ReportDocumentComposer.Composed compuesto =
                reportDocumentComposer.compose(reporte, tipoDelEquipo(reporte.getIdEquipoCliente()));

        return new ACongelar(compuesto, CalibrationSource.atClose(compuesto.documento(), reporte, diaDelCierre));
    }

    /**
     * Guarda las versiones del logo y de la firma que el documento lleva, si lleva, y lo devuelve como se congela. Una
     * calibración congela además lo que calculó ese día (versión 4, 2026-12-11): desde aquí su informe no se vuelve a
     * calcular.
     */
    private ReportDocument congelar(ACongelar aCongelar) {
        ReportDocumentComposer.Composed compuesto = aCongelar.compuesto();
        if (compuesto.logo() != null) {
            documentImageStorePort.store(compuesto.logo());
        }
        if (compuesto.firmaIngeniero() != null) {
            documentImageStorePort.store(compuesto.firmaIngeniero());
        }

        return aCongelar.calculada()
                .map(calculada -> CalibrationSource.freeze(aCongelar.documento(), calculada))
                .orElse(aCongelar.documento());
    }

    /** Una imagen congelada por su huella; nula sin huella. */
    private DocumentImage imagen(String huella) {
        return huella == null ? null : documentImageStorePort.find(huella).orElse(null);
    }

    /**
     * Retira un borrador, que desde {@code V50} es sacar su equipo de la orden: lo hace el servicio de
     * órdenes, con su regla —una orden ejecutada ya no cambia de equipos—. Uno cerrado no se retira, se
     * sustituye: retirarlo dejaría el equipo fuera de una orden en la que sí se le prestó el servicio.
     */
    @Override
    @Transactional
    public void discard(DiscardServiceReportCommand command) {
        ServiceReport reporte = findById(command.id(), ReadScope.unrestricted());

        if (!reporte.isEstadoActivo()) {
            return;
        }
        if (reporte.getEstado() == ReportState.FINALIZADO) {
            throw new IllegalStateException("El reporte " + reporte.numero() + " esta cerrado: no se retira,"
                    + " se sustituye");
        }

        workOrderServicePort.removeEquipment(
                new RemoveEquipmentFromWorkOrderCommand(reporte.getIdOrdenTrabajo(), reporte.getIdEquipoCliente()));
    }

    // ---------------------------------------------------------------------------

    /**
     * Persiste y publica lo que el agregado decidió que ocurrió.
     *
     * <p>Se publican los eventos del agregado recibido y no los del devuelto por el almacén: el
     * segundo se rehidrata y por eso viene sin ninguno.
     */
    private ServiceReport persistAndPublish(ServiceReport reporte) {
        ServiceReport guardado = serviceReportPersistencePort.save(reporte);
        reporte.pullEvents().forEach(eventDispatcherPort::dispatch);

        return guardado;
    }

    /**
     * El reporte, para escribir en él: con su orden empezada (V50).
     *
     * <p>Un reporte cuenta lo que se hizo, y en una orden todavía en {@code CREADA} no se ha hecho nada.
     * Hasta {@code V50} eso se comprobaba al abrirlo; desde entonces el borrador nace al añadir el equipo,
     * aunque la orden no haya empezado, y la regla pasa a cada escritura. Una orden ya {@code EJECUTADA}
     * sí admite escribir —el sustituto de un reporte cerrado se rellena después—; una cancelada, no.
     *
     * <p>Las escrituras recuperan el reporte sin restricción: el alcance acota lecturas, y escribir en un
     * reporte exige {@code report.write}.
     */
    private ServiceReport paraEscribir(UUID id) {
        ServiceReport reporte = findById(id, ReadScope.unrestricted());
        WorkOrder orden = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted());

        if (!orden.isEstadoActivo()) {
            throw new IllegalStateException(
                    "No se escribe en un reporte de una orden cancelada: " + orden.getId());
        }
        if (orden.getEstadoEjecucion() == ExecutionState.CREADA) {
            throw new IllegalStateException("La orden " + orden.numero() + " no ha empezado: un reporte cuenta"
                    + " lo que se hizo, y todavia no se ha hecho nada");
        }

        return reporte;
    }

    /**
     * Traduce las lecturas recibidas y las comprueba contra la configuración del tipo.
     *
     * <p><b>Cinco reglas</b>, y cada una tapa un reporte que de otro modo saldría impreso diciendo algo
     * falso: que el tipo se verifique, que la lectura señale una <b>verificación activa de ese tipo</b>,
     * que señale un punto activo <b>de esa verificación</b> —o ninguno, si la modalidad de esa
     * verificación es variable—, que su número no pase de las lecturas que esa verificación declara, y
     * que la unidad sea la de la verificación y no la que venga escrita.
     *
     * <p><b>Todo se razona por verificación desde el 2026-10-03.</b> Antes se razonaba por tipo, porque
     * un tipo tenía una sola modalidad; ahora un termohigrómetro puede tener la temperatura con patrón
     * constante y la humedad con patrón y equipo variables, de modo que «¿lleva punto esta lectura?» no
     * tiene una respuesta para todo el aparato.
     */
    private List<VerificationReading> traducirLecturas(
            EquipmentType tipo, List<VerificationReadingCommand> lecturas) {

        if (!tipo.isVerificable()) {
            throw new IllegalArgumentException("El tipo de equipo " + tipo.getNombre()
                    + " no se verifica: no hay lecturas que registrarle");
        }
        if (lecturas == null || lecturas.isEmpty()) {
            throw new IllegalArgumentException(
                    "Registrar una verificacion sin lecturas no es registrar nada");
        }

        return lecturas.stream().map(lectura -> traducirLectura(tipo, lectura)).toList();
    }

    private VerificationReading traducirLectura(
            EquipmentType tipo, VerificationReadingCommand lectura) {

        TypeVerification verificacion = requireActiveVerification(tipo, lectura.idVerificacion());

        return verificacion.modalidad() == VerificationMode.PATRON_EQUIPO_VARIABLE
                ? sinPunto(tipo, verificacion, lectura)
                : enPunto(tipo, verificacion, lectura);
    }

    /**
     * Que la verificación señalada sea una de las que el tipo declara hoy.
     *
     * <p>Activa y no cualquiera: un reporte nuevo no se puede llenar contra una configuración retirada,
     * aunque los reportes viejos sigan apuntando a ella para poder imprimirse.
     */
    private TypeVerification requireActiveVerification(EquipmentType tipo, UUID idVerificacion) {
        if (idVerificacion == null) {
            throw new IllegalArgumentException("El tipo " + tipo.getNombre() + " se verifica en "
                    + tipo.verificacionesActivas().size()
                    + " magnitudes: toda lectura declara a cual pertenece");
        }

        return tipo.verificacionesActivas().stream()
                .filter(activa -> activa.id().equals(idVerificacion))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("La verificacion " + idVerificacion
                        + " no es una verificacion activa del tipo " + tipo.getNombre()));
    }

    /** Con patrón y equipo variables no hay punto; la unidad sale igualmente de la verificación. */
    private VerificationReading sinPunto(
            EquipmentType tipo, TypeVerification verificacion, VerificationReadingCommand lectura) {

        if (lectura.idPuntoVerificacion() != null) {
            throw new IllegalArgumentException("La verificacion de "
                    + verificacion.magnitud().nombre() + " del tipo " + tipo.getNombre()
                    + " se hace con patron y equipo variables: no tiene puntos, y se recibio el "
                    + lectura.idPuntoVerificacion());
        }

        return VerificationReading.of(verificacion.id(), null, lectura.secuencia(),
                lectura.valorPatron(), lectura.valorEquipo());
    }

    /** Con una modalidad constante toda lectura se toma en un punto declarado de esa verificación. */
    private VerificationReading enPunto(
            EquipmentType tipo, TypeVerification verificacion, VerificationReadingCommand lectura) {

        if (lectura.idPuntoVerificacion() == null) {
            throw new IllegalArgumentException("La verificacion de "
                    + verificacion.magnitud().nombre() + " del tipo " + tipo.getNombre()
                    + " se hace en " + verificacion.puntosActivos().size()
                    + " puntos: toda lectura declara en cual se tomo");
        }

        // De esa verificacion, no del tipo: con el modelo anterior un punto de temperatura habria
        // servido para una lectura de humedad, porque los puntos colgaban del aparato entero.
        VerificationPoint punto = verificacion.puntosActivos().stream()
                .filter(activo -> activo.id().equals(lectura.idPuntoVerificacion()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("El punto "
                        + lectura.idPuntoVerificacion() + " no es un punto activo de la verificacion de "
                        + verificacion.magnitud().nombre() + " del tipo " + tipo.getNombre()));

        // Una lectura por punto desde V74 (2026-12-14, decidido por el usuario). Hasta ese dia la
        // verificacion declaraba cuantas (cantidadDatos) y esto rechazaba la que pasara de ahi; lo que se
        // repetia era el punto, y dos puntos con el mismo valor son ahora dos puntos, cada uno con la suya.
        if (lectura.secuencia() != 1) {
            throw new IllegalArgumentException("En un punto se toma una sola lectura, y se recibio la numero "
                    + lectura.secuencia());
        }

        // La unidad no viaja en el comando ni en la lectura: es la de la verificacion, desde V51 leida del
        // tipo mientras el reporte es borrador y del documento al cerrarlo.
        return VerificationReading.of(verificacion.id(), punto.id(), lectura.secuencia(),
                lectura.valorPatron(), lectura.valorEquipo());
    }

    /**
     * La verificación está completa, o el equipo quedó fuera de servicio.
     *
     * <p><b>La excepción no es una concesión, es el caso normal de un equipo averiado</b>: a un equipo
     * que no enciende no se le puede tomar una lectura, y exigirlas obligaría a inventárselas para poder
     * cerrar el reporte que precisamente dice que está fuera de servicio.
     *
     * <p><b>Se exige por verificación, y eso es más estricto que antes.</b> Con una modalidad constante
     * se pide la lectura de cada punto activo de esa verificación —una, desde {@code V74}; hasta el
     * 2026-12-14 eran las {@code cantidadDatos} que la verificación declaraba—; con patrón y equipo
     * variables, al menos una <b>de esa verificación</b>, porque cuántas tomar lo decide el ingeniero.
     * Con el modelo anterior, un termohigrómetro con las dos magnitudes variables se habría podido
     * cerrar con una sola lectura de temperatura y ninguna de humedad.
     */
    private void requireCompleteVerification(ServiceReport reporte) {
        EquipmentType tipo = tipoDelEquipo(reporte.getIdEquipoCliente());

        if (!tipo.isVerificable() || reporte.getResultado() == ServiceResult.FUERA_DE_SERVICIO) {
            return;
        }

        List<VerificationReading> tomadas = reporte.lecturasActivas();

        for (TypeVerification verificacion : tipo.verificacionesActivas()) {
            List<VerificationReading> suyas = tomadas.stream()
                    .filter(lectura -> lectura.idVerificacion().equals(verificacion.id()))
                    .toList();

            if (verificacion.modalidad() == VerificationMode.PATRON_EQUIPO_VARIABLE) {
                if (suyas.isEmpty()) {
                    throw new IllegalStateException("El tipo " + tipo.getNombre() + " verifica "
                            + verificacion.magnitud().nombre()
                            + ", y este reporte no tiene ninguna lectura de esa magnitud");
                }

                continue;
            }

            // Por identificador y no por valor: dos puntos con el mismo valor (98 y 98) son dos puntos, y
            // la lectura de uno no cubre al otro. La posicion va en el mensaje por lo mismo.
            for (VerificationPoint punto : verificacion.puntosActivos()) {
                boolean tieneLectura = suyas.stream()
                        .anyMatch(lectura -> Objects.equals(lectura.idPuntoVerificacion(), punto.id()));

                if (!tieneLectura) {
                    throw new IllegalStateException("El punto " + punto.valor().stripTrailingZeros().toPlainString()
                            + " " + verificacion.unidad().simbolo() + " (posicion " + punto.orden() + ") de "
                            + verificacion.magnitud().nombre() + " no tiene lectura");
                }
            }
        }
    }

    /**
     * La plantilla con que se cierra el reporte si es de calibración, por la regla única de
     * {@link CalibrationEligibility}: la misma con que {@code CalibrationReportService} admite una calibración, la
     * del compositor del informe y la del reparto de los patrones de la orden.
     */
    private Optional<CalibrationTemplate> plantillaDeCalibracion(ServiceReport reporte, Supplier<UUID> idTipo) {
        return CalibrationEligibility.templateFor(reporte,
                () -> workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted())
                        .getTipoServicio(),
                () -> calibrationTemplateServicePort.templateOf(idTipo.get()));
    }

    /**
     * Un reporte de calibración no admite lecturas ni patrones de verificación (decidido el 2026-12-10): desde que
     * existe, sus lecturas son las de los parámetros de la plantilla. Se rechaza con el mismo 409 de las demás
     * escrituras de calibración que no encajan.
     */
    private void exigirSinCalibracion(ServiceReport reporte, Supplier<UUID> idTipo, String accion) {
        if (plantillaDeCalibracion(reporte, idTipo).isPresent()) {
            throw new CalibrationNotApplicableException("No se puede " + accion + " en un reporte de calibración: sus"
                    + " lecturas son las de los parámetros de la plantilla, en /calibration");
        }
    }

    /**
     * Una calibración se cierra completa o fuera de servicio, y lo que falta lo dice {@link CalibrationEvaluator}: la
     * misma lectura que la pantalla enseña, de modo que lo que se muestra completo es lo que se cierra, y la misma que
     * el cierre congela.
     *
     * <p>Completa es: las cuatro condiciones ambientales, y por cada parámetro de la plantilla de hoy su resolución,
     * al menos un patrón copiado en su unidad y con el certificado vigente el día del cierre, y todas las lecturas de
     * todos sus puntos, al día con la plantilla. {@code FUERA_DE_SERVICIO} exime de las lecturas y de la resolución
     * —a un equipo que no enciende no se le puede tomar una lectura— y de nada más. Y <b>un solo punto fuera del
     * EMP impide el resultado {@code OPERATIVO}</b> (D7): con restricciones o fuera de servicio sí.
     *
     * <p>Solo cuentan los parámetros que la plantilla todavía tiene: los que quedaron huérfanos no se imprimen y sus
     * patrones no impiden cerrar. Y se cierra contra una plantilla declarada: una vaciada en el catálogo no dice qué
     * medir. Las dos cosas se leen del documento que se congela, la misma fotografía, y no de otra lectura del
     * catálogo.
     */
    private static void requireCompleteCalibration(ACongelar aCongelar) {
        CalibrationSnapshot congelada = aCongelar.documento().calibracion();
        if (congelada == null) {
            throw new IllegalStateException("No se puede cerrar la calibración: el informe no lleva la plantilla de"
                    + " calibración del tipo de equipo");
        }
        if (congelada.parametros().isEmpty()) {
            throw new IllegalStateException("No se puede cerrar la calibración: el tipo de equipo ya no tiene plantilla"
                    + " de calibración");
        }

        CalibrationEvaluation calculada = aCongelar.calculada().orElseThrow();
        if (!calculada.completo()) {
            throw new IllegalStateException("No se puede cerrar la calibración: falta "
                    + String.join("; ", calculada.faltantes()));
        }
    }

    /**
     * Cada verificación con lecturas dice contra qué patrón se tomaron (V30). El agregado lo exige
     * también al cerrar, pero solo conoce el identificador de la verificación; aquí se tiene el tipo
     * delante y el mensaje puede decir «temperatura» en vez de un UUID.
     */
    private void requireStandardsForReadings(ServiceReport reporte) {
        List<VerificationReading> tomadas = reporte.lecturasActivas();
        if (tomadas.isEmpty()) {
            return;
        }

        EquipmentType tipo = tipoDelEquipo(reporte.getIdEquipoCliente());
        for (TypeVerification verificacion : tipo.getVerificaciones()) {
            boolean medida = tomadas.stream().anyMatch(l -> l.idVerificacion().equals(verificacion.id()));
            boolean conPatron = reporte.patronesActivos().stream()
                    .anyMatch(usado -> usado.idVerificacion().equals(verificacion.id()));

            if (medida && !conPatron) {
                throw new IllegalStateException("No se puede cerrar el reporte: la verificacion de "
                        + verificacion.magnitud().nombre() + " tiene lecturas y no dice contra que patron"
                        + " se tomaron");
            }
        }
    }

    /**
     * El tipo de equipo de una unidad, caminando la cadena del catálogo.
     *
     * <p>Cuatro consultas: unidad → modelo → equipo del catálogo → tipo. Así está construido el
     * catálogo —«equipo» es a la vez categoría y máquina— y ninguna de las tres tablas intermedias
     * guarda un atajo hacia el tipo. Se deja en un solo método para que el coste sea visible y para
     * que el día que haga falta un atajo se sepa exactamente dónde ponerlo.
     */
    private EquipmentType tipoDelEquipo(UUID idEquipoCliente) {
        // Sin restriccion: resuelve la forma de la tabla de verificacion, no datos de un cliente, y
        // quien entra a este camino ya paso por la comprobacion de su propio recurso.
        ClientEquipment unidad = clientEquipmentServicePort.findById(idEquipoCliente, ReadScope.unrestricted());
        UUID idEquipoCatalogo = modelServicePort.findById(unidad.getIdModelo()).getIdEquipo();
        UUID idTipo = equipmentServicePort.findById(idEquipoCatalogo).getIdTipoEquipo();

        return equipmentTypeServicePort.findById(idTipo);
    }
}
