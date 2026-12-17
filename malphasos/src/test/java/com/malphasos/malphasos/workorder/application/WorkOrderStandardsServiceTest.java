package com.malphasos.malphasos.workorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.CatalogOffer;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderReportsPort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderStandardsPersistencePort;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.WorkOrderStandardsCatalog;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.WorkOrderStandardsService;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.commands.AssignWorkOrderStandardsCommand;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Lo que el esquema no expresa de los patrones de una orden (V60): el tipo tiene que tener equipos en ella,
 * cada patrón existir, estar activo y caber en alguna verificación del tipo, y la orden no estar ejecutada.
 * Y que el cambio llegue a sus reportes.
 */
@ExtendWith(MockitoExtension.class)
class WorkOrderStandardsServiceTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID TIPO = UUID.randomUUID();
    private static final UUID EQUIPO = UUID.randomUUID();

    @Mock private WorkOrderStandardsPersistencePort workOrderStandardsPersistencePort;
    @Mock private WorkOrderServicePort workOrderServicePort;
    @Mock private WorkOrderReportsPort workOrderReportsPort;
    @Mock private ClientEquipmentServicePort clientEquipmentServicePort;
    @Mock private ReferenceStandardServicePort referenceStandardServicePort;
    @Mock private WorkOrderStandardsCatalog workOrderStandardsCatalog;
    @Mock private EventDispatcherPort eventDispatcherPort;

    @InjectMocks private WorkOrderStandardsService service;

    private static WorkOrder unaOrden(ExecutionState estado) {
        return WorkOrder.rehydrate(ORDEN, UUID.randomUUID(), UUID.randomUUID(), LocalDate.now(), Periodicity.ANUAL,
                ServiceType.PREVENTIVO, estado, UUID.randomUUID(), true);
    }

    private static ReferenceStandard unPatron(boolean activo) {
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Simulador", null, "S-1", "CAL-1",
                LocalDate.now().plusYears(1), ReferenceStandardSheet.VACIA, activo, List.of());
    }

    /** Una orden con un equipo del tipo, que hoy lleva estos patrones para él. */
    private void unaOrdenConElTipo(ExecutionState estado, UUID... lleva) {
        when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted())).thenReturn(unaOrden(estado));
        lenient().when(workOrderReportsPort.activeReports(ORDEN)).thenReturn(
                List.of(new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO, "ABC123", false)));
        lenient().when(clientEquipmentServicePort.equipmentTypesOf(List.of(EQUIPO))).thenReturn(Map.of(EQUIPO, TIPO));
        lenient().when(workOrderStandardsPersistencePort.find(ORDEN, TIPO))
                .thenReturn(WorkOrderStandards.rehydrate(ORDEN, TIPO, List.of(lleva)));
        lenient().when(workOrderStandardsPersistencePort.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void elCatalogoAdmite(ReferenceStandard... patrones) {
        for (ReferenceStandard patron : patrones) {
            lenient().when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
        }
        when(workOrderStandardsCatalog.admitted(TIPO, ServiceType.PREVENTIVO)).thenReturn(
                java.util.Arrays.stream(patrones).map(ReferenceStandard::getId)
                        .collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    @DisplayName("fijarlos los guarda, lo anuncia y lleva a los reportes lo que se puso y lo que se quito")
    void fijarLlegaALosReportes() {
        ReferenceStandard viejo = unPatron(true);
        ReferenceStandard nuevo = unPatron(true);
        ReferenceStandard sigue = unPatron(true);
        unaOrdenConElTipo(ExecutionState.EN_EJECUCION, viejo.getId(), sigue.getId());
        elCatalogoAdmite(viejo, nuevo, sigue);

        WorkOrderStandards fijados = service.assign(
                new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(sigue.getId(), nuevo.getId())));

        assertThat(fijados.getPatrones()).containsExactlyInAnyOrder(sigue.getId(), nuevo.getId());
        verify(workOrderStandardsPersistencePort).save(any());
        verify(eventDispatcherPort).dispatch(any());
        verify(workOrderReportsPort).applyStandards(ORDEN, ServiceType.PREVENTIVO, TIPO, Set.of(nuevo.getId()), Set.of(viejo.getId()));
    }

    @Test
    @DisplayName("fijar lo mismo no guarda, no anuncia y no toca los reportes")
    void loMismo() {
        ReferenceStandard patron = unPatron(true);
        unaOrdenConElTipo(ExecutionState.CREADA, patron.getId());
        elCatalogoAdmite(patron);

        service.assign(new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(patron.getId())));

        verify(workOrderStandardsPersistencePort, never()).save(any());
        verify(workOrderReportsPort, never()).applyStandards(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("un tipo sin equipos en la orden no lleva patrones")
    void tipoSinEquipos() {
        unaOrdenConElTipo(ExecutionState.CREADA);

        assertThatIllegalArgumentException().isThrownBy(() -> service.assign(
                        new AssignWorkOrderStandardsCommand(ORDEN, UUID.randomUUID(), List.of())))
                .withMessageContaining("no tiene equipos del tipo");
        verify(workOrderStandardsPersistencePort, never()).save(any());
    }

    @Test
    @DisplayName("un patron que el catalogo no admite en ninguna verificacion del tipo no entra")
    void fueraDelCatalogo() {
        ReferenceStandard admitido = unPatron(true);
        ReferenceStandard ajeno = unPatron(true);
        unaOrdenConElTipo(ExecutionState.CREADA);
        elCatalogoAdmite(admitido);
        when(referenceStandardServicePort.findById(ajeno.getId())).thenReturn(ajeno);

        assertThatIllegalArgumentException().isThrownBy(() -> service.assign(
                        new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(ajeno.getId()))))
                .withMessageContaining("no es de los que el catálogo admite");
        verify(workOrderStandardsPersistencePort, never()).save(any());
    }

    @Test
    @DisplayName("un patron retirado no se anade, pero el que ya llevaba se puede quedar")
    void retirado() {
        ReferenceStandard yaEstaba = unPatron(false);
        ReferenceStandard nuevo = unPatron(false);
        unaOrdenConElTipo(ExecutionState.CREADA, yaEstaba.getId());
        elCatalogoAdmite(yaEstaba, nuevo);

        assertThatIllegalArgumentException().isThrownBy(() -> service.assign(
                        new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(yaEstaba.getId(), nuevo.getId()))))
                .withMessageContaining("retirado");

        assertThat(service.assign(new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(yaEstaba.getId())))
                .getPatrones()).containsExactly(yaEstaba.getId());
    }

    @Test
    @DisplayName("un patron que no existe se dice con su propia excepcion")
    void noExiste() {
        unaOrdenConElTipo(ExecutionState.CREADA);
        UUID inventado = UUID.randomUUID();
        when(workOrderStandardsCatalog.admitted(TIPO, ServiceType.PREVENTIVO)).thenReturn(Set.of());
        when(referenceStandardServicePort.findById(inventado)).thenThrow(new ReferenceStandardNotFoundException(inventado));

        assertThatThrownBy(() -> service.assign(new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(inventado))))
                .isInstanceOf(ReferenceStandardNotFoundException.class);
    }

    @Test
    @DisplayName("en una orden ejecutada no se cambian")
    void ejecutada() {
        unaOrdenConElTipo(ExecutionState.EJECUTADA);

        assertThatIllegalStateException().isThrownBy(() -> service.assign(
                        new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of())))
                .withMessageContaining("ya ejecutada");
        verify(workOrderStandardsPersistencePort, never()).save(any());
    }

    @Test
    @DisplayName("consultarlos da uno por tipo con equipos en la orden, vacio si no lleva ninguno")
    void consultar() {
        when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted())).thenReturn(unaOrden(ExecutionState.CREADA));
        UUID otroEquipo = UUID.randomUUID();
        UUID otroTipo = UUID.randomUUID();
        UUID patron = UUID.randomUUID();
        when(workOrderReportsPort.activeReports(ORDEN)).thenReturn(List.of(
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO, "ABC123", false),
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), otroEquipo, "DEF456", false)));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(EQUIPO, otroEquipo)))
                .thenReturn(Map.of(EQUIPO, TIPO, otroEquipo, otroTipo));
        when(workOrderStandardsPersistencePort.findByWorkOrder(ORDEN))
                .thenReturn(List.of(WorkOrderStandards.rehydrate(ORDEN, TIPO, List.of(patron))));

        assertThat(service.standardsOf(ORDEN, ReadScope.unrestricted()))
                .extracting(WorkOrderStandards::getIdTipoEquipo, WorkOrderStandards::getPatrones)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(TIPO, Set.of(patron)),
                        org.assertj.core.groups.Tuple.tuple(otroTipo, Set.of()));
    }

    private static WorkOrder unaOrdenDe(ServiceType servicio) {
        return WorkOrder.rehydrate(ORDEN, UUID.randomUUID(), UUID.randomUUID(), LocalDate.now(), Periodicity.ANUAL,
                servicio, ExecutionState.EN_EJECUCION, UUID.randomUUID(), true);
    }

    @Test
    @DisplayName("en una orden de calibracion se piden al catalogo los admitidos de calibracion: el tipo de servicio llega")
    void asignarEnUnaOrdenDeCalibracion() {
        ReferenceStandard deLaPlantilla = unPatron(true);
        when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                .thenReturn(unaOrdenDe(ServiceType.CALIBRACION));
        when(workOrderReportsPort.activeReports(ORDEN)).thenReturn(
                List.of(new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO, "ABC123", false)));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(EQUIPO))).thenReturn(Map.of(EQUIPO, TIPO));
        when(workOrderStandardsPersistencePort.find(ORDEN, TIPO)).thenReturn(WorkOrderStandards.empty(ORDEN, TIPO));
        when(workOrderStandardsPersistencePort.save(any())).thenAnswer(i -> i.getArgument(0));
        when(referenceStandardServicePort.findById(deLaPlantilla.getId())).thenReturn(deLaPlantilla);
        // Solo en una orden de calibracion el catalogo admite este patron: si el servicio pidiera los de otro
        // tipo de servicio, rechazaria.
        when(workOrderStandardsCatalog.admitted(TIPO, ServiceType.CALIBRACION)).thenReturn(Set.of(deLaPlantilla.getId()));

        WorkOrderStandards fijados =
                service.assign(new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(deLaPlantilla.getId())));

        assertThat(fijados.getPatrones()).containsExactly(deLaPlantilla.getId());
        // El reparto a los reportes también sabe que es una calibración: con otro tipo de servicio, un borrador
        // recién abierto recibiría los patrones como de verificación y no en los parámetros.
        verify(workOrderReportsPort).applyStandards(
                ORDEN, ServiceType.CALIBRACION, TIPO, Set.of(deLaPlantilla.getId()), Set.of());
    }

    @Test
    @DisplayName("el mismo patron en una orden preventiva se rechaza: el catalogo no lo admite para ese servicio")
    void asignarEnUnaOrdenPreventiva() {
        ReferenceStandard deLaPlantilla = unPatron(true);
        unaOrdenConElTipo(ExecutionState.CREADA);
        when(referenceStandardServicePort.findById(deLaPlantilla.getId())).thenReturn(deLaPlantilla);
        when(workOrderStandardsCatalog.admitted(TIPO, ServiceType.PREVENTIVO)).thenReturn(Set.of());

        org.assertj.core.api.Assertions.assertThatIllegalArgumentException().isThrownBy(() -> service.assign(
                new AssignWorkOrderStandardsCommand(ORDEN, TIPO, List.of(deLaPlantilla.getId()))));
        verify(workOrderStandardsPersistencePort, never()).save(any());
    }

    @Test
    @DisplayName("la lista con lo admitido lee la orden una vez y pide al catalogo lo admitido de cada tipo con su tipo de servicio")
    void listaConLosAdmitidos() {
        UUID otroEquipo = UUID.randomUUID();
        UUID otroTipo = UUID.randomUUID();
        UUID puesto = UUID.randomUUID();
        UUID soloDeCalibracion = UUID.randomUUID();
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(workOrderServicePort.findById(ORDEN, alcance)).thenReturn(unaOrdenDe(ServiceType.CALIBRACION));
        when(workOrderReportsPort.activeReports(ORDEN)).thenReturn(List.of(
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO, "ABC123", false),
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), otroEquipo, "DEF456", false)));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(EQUIPO, otroEquipo)))
                .thenReturn(Map.of(EQUIPO, TIPO, otroEquipo, otroTipo));
        when(workOrderStandardsPersistencePort.findByWorkOrder(ORDEN))
                .thenReturn(List.of(WorkOrderStandards.rehydrate(ORDEN, TIPO, List.of(puesto))));
        when(workOrderStandardsCatalog.offer(TIPO, ServiceType.CALIBRACION))
                .thenReturn(new CatalogOffer(Set.of(puesto, soloDeCalibracion), List.of()));
        when(workOrderStandardsCatalog.offer(otroTipo, ServiceType.CALIBRACION))
                .thenReturn(new CatalogOffer(Set.of(), List.of()));

        assertThat(service.standardsWithAdmittedOf(ORDEN, alcance))
                .extracting(oferta -> oferta.patrones().getIdTipoEquipo(), oferta -> oferta.patrones().getPatrones(),
                        oferta -> oferta.catalogo().admitidos())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(TIPO, Set.of(puesto), Set.of(puesto, soloDeCalibracion)),
                        org.assertj.core.groups.Tuple.tuple(otroTipo, Set.of(), Set.of()));
        // La orden se lee una vez, con el alcance pedido, y no una por tipo.
        verify(workOrderServicePort, times(1)).findById(ORDEN, alcance);
    }

    @Test
    @DisplayName("la lista con lo admitido de una orden fuera del alcance falla como la orden, sin consultar el catalogo")
    void listaFueraDelAlcance() {
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(workOrderServicePort.findById(ORDEN, alcance))
                .thenThrow(new com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException(ORDEN));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.standardsWithAdmittedOf(ORDEN, alcance))
                .isInstanceOf(com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException.class);
        verify(workOrderStandardsCatalog, never()).admitted(any(), any());
        // Ni los parametros de la plantilla: fuera del alcance no se cuenta que la orden calibra.
        verify(workOrderStandardsCatalog, never()).offer(any(), any());
    }

    @Test
    @DisplayName("offerFor pregunta al catalogo lo admitido y los parametros con el tipo de servicio de la orden y con el"
            + " alcance pedido, sin releer lo que la orden lleva: quien lo pide acaba de asignarlo")
    void ofertaDeLaOrden() {
        UUID patron = UUID.randomUUID();
        ReadScope alcance = ReadScope.unrestricted();
        WorkOrderStandardsOffer.ParameterOffer presion = new WorkOrderStandardsOffer.ParameterOffer(
                UUID.randomUUID(), "Presion", UUID.randomUUID(), "mmHg", Set.of(patron));
        when(workOrderServicePort.findById(ORDEN, alcance)).thenReturn(unaOrdenDe(ServiceType.CALIBRACION));
        when(workOrderStandardsCatalog.offer(TIPO, ServiceType.CALIBRACION))
                .thenReturn(new CatalogOffer(Set.of(patron), List.of(presion)));

        CatalogOffer oferta = service.offerFor(ORDEN, TIPO, alcance);

        assertThat(oferta.admitidos()).containsExactly(patron);
        assertThat(oferta.parametros()).containsExactly(presion);
        verify(workOrderStandardsPersistencePort, never()).find(any(), any());
        verify(workOrderStandardsPersistencePort, never()).findByWorkOrder(any());
    }

    @Test
    @DisplayName("offerFor de una orden fuera del alcance falla como la orden: no cuenta que existe")
    void ofertaFueraDelAlcance() {
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(workOrderServicePort.findById(ORDEN, alcance))
                .thenThrow(new com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException(ORDEN));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.offerFor(ORDEN, TIPO, alcance))
                .isInstanceOf(com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException.class);
        verify(workOrderStandardsCatalog, never()).admitted(any(), any());
        verify(workOrderStandardsCatalog, never()).offer(any(), any());
    }

    @Test
    @DisplayName("la lista con lo admitido lleva los parametros que el catalogo da para cada tipo con el servicio de la orden")
    void listaConLosParametros() {
        UUID otroEquipo = UUID.randomUUID();
        UUID otroTipo = UUID.randomUUID();
        WorkOrderStandardsOffer.ParameterOffer presion = new WorkOrderStandardsOffer.ParameterOffer(
                UUID.randomUUID(), "Presion", UUID.randomUUID(), "mmHg", Set.of());
        ReadScope alcance = ReadScope.unrestricted();
        when(workOrderServicePort.findById(ORDEN, alcance)).thenReturn(unaOrdenDe(ServiceType.CALIBRACION));
        when(workOrderReportsPort.activeReports(ORDEN)).thenReturn(List.of(
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO, "ABC123", false),
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), otroEquipo, "DEF456", false)));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(EQUIPO, otroEquipo)))
                .thenReturn(Map.of(EQUIPO, TIPO, otroEquipo, otroTipo));
        when(workOrderStandardsPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of());
        when(workOrderStandardsCatalog.offer(TIPO, ServiceType.CALIBRACION))
                .thenReturn(new CatalogOffer(Set.of(), List.of(presion)));
        when(workOrderStandardsCatalog.offer(otroTipo, ServiceType.CALIBRACION))
                .thenReturn(new CatalogOffer(Set.of(), List.of()));

        assertThat(service.standardsWithAdmittedOf(ORDEN, alcance))
                .extracting(oferta -> oferta.patrones().getIdTipoEquipo(), oferta -> oferta.catalogo().parametros())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(TIPO, List.of(presion)),
                        org.assertj.core.groups.Tuple.tuple(otroTipo, List.of()));
    }
}
