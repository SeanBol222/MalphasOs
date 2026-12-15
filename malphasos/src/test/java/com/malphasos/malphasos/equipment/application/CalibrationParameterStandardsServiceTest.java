package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.CalibrationParameterStandardsService;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Las reglas que el servicio de patrones por parámetro comprueba fuera del agregado. Cada guarda se prueba
 * con el camino que guardaría estubado como si fuera a funcionar, y se verifica que no se guardó nada.
 */
@ExtendWith(MockitoExtension.class)
class CalibrationParameterStandardsServiceTest {

    @Mock private CalibrationParameterStandardsPersistencePort standardsPort;
    @Mock private CalibrationTemplatePersistencePort templatePort;
    @Mock private EquipmentTypePersistencePort typePort;
    @Mock private ReferenceStandardPersistencePort referencePort;
    @Mock private EventDispatcherPort dispatcher;

    @InjectMocks private CalibrationParameterStandardsService service;

    private final UUID idTipo = UUID.randomUUID();
    private UUID idParametro;
    private CalibrationTemplate plantilla;

    @BeforeEach
    void unaPlantilla() {
        plantilla = CalibrationTemplate.create("Báscula de piso", CalibrationFamily.BALANZAS, "Método",
                List.of(new ParameterDraft(null, "Masa", UUID.randomUUID(), false,
                        List.of(new TestDraft(CalibrationShape.EXACTITUD, null, null,
                                List.of(new PointDraft(new BigDecimal("1"), null, new BigDecimal("1"), false)))))));
        plantilla.assignTypes(List.of(idTipo));
        plantilla.pullEvents();
        idParametro = plantilla.getParametros().getFirst().id();
        lenient().when(typePort.findById(idTipo)).thenReturn(Optional.of(tipo(true)));
        lenient().when(templatePort.findByType(idTipo)).thenReturn(Optional.of(plantilla));
        lenient().when(templatePort.findById(plantilla.getId())).thenReturn(Optional.of(plantilla));
        lenient().when(standardsPort.findByParameter(any()))
                .thenAnswer(i -> CalibrationParameterStandards.empty(i.getArgument(0)));
        lenient().when(standardsPort.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private EquipmentType tipo(boolean activo) {
        return EquipmentType.rehydrate(idTipo, "Balanza", "D", "C", "E", null, null, List.of(), activo);
    }

    private ReferenceStandard patron(boolean activo) {
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "S-" + System.nanoTime(), "C-1",
                LocalDate.of(2027, 1, 1), ReferenceStandardSheet.VACIA, activo, List.of());
    }

    private AssignCalibrationParameterStandardsCommand asignar(UUID parametro, UUID... patrones) {
        return new AssignCalibrationParameterStandardsCommand(plantilla.getId(), parametro, List.of(patrones));
    }

    @Test
    @DisplayName("con parámetro de la plantilla y patrones vigentes, se guarda y se publica")
    void asignaYPublica() {
        ReferenceStandard pesas = patron(true);
        when(referencePort.findById(pesas.getId())).thenReturn(Optional.of(pesas));

        CalibrationParameterStandards guardados = service.assign(asignar(idParametro, pesas.getId()));

        assertThat(guardados.getPatrones()).containsExactly(pesas.getId());
        verify(dispatcher).dispatchAll(any());
    }

    @Test
    @DisplayName("un tipo que no existe es 404 del tipo al leer por el tipo")
    void tipoInexistente() {
        UUID otro = UUID.randomUUID();
        when(typePort.findById(otro)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.standardsOf(otro)).isInstanceOf(EquipmentTypeNotFoundException.class);
    }

    @Test
    @DisplayName("un tipo sin calibración no tiene patrones por parámetro: lista vacía")
    void tipoSinCalibracion() {
        UUID otro = UUID.randomUUID();
        when(typePort.findById(otro)).thenReturn(Optional.of(tipo(true)));
        when(templatePort.findByType(otro)).thenReturn(Optional.empty());

        assertThat(service.standardsOf(otro)).isEmpty();
    }

    @Test
    @DisplayName("una calibración que no existe es 404 de la calibración, al leer y al escribir")
    void calibracionInexistente() {
        UUID otra = UUID.randomUUID();
        when(templatePort.findById(otra)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.standardsOfCalibration(otra))
                .isInstanceOf(CalibrationTemplateNotFoundException.class);
        assertThatThrownBy(() -> service.assign(new AssignCalibrationParameterStandardsCommand(otra, idParametro,
                        List.of())))
                .isInstanceOf(CalibrationTemplateNotFoundException.class);
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("a una calibración retirada no se le asignan patrones")
    void calibracionRetirada() {
        plantilla.retire();

        assertThatThrownBy(() -> service.assign(asignar(idParametro)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("la lectura por la calibración pide una entrada por parámetro vigente")
    void lecturaPorLaCalibracion() {
        when(standardsPort.findByParameters(List.of(idParametro)))
                .thenReturn(List.of(CalibrationParameterStandards.empty(idParametro)));

        assertThat(service.standardsOfCalibration(plantilla.getId())).singleElement()
                .satisfies(p -> assertThat(p.getIdParametro()).isEqualTo(idParametro));
    }

    @Test
    @DisplayName("un parámetro que no es de la calibración es 404 del parámetro")
    void parametroAjeno() {
        assertThatThrownBy(() -> service.assign(asignar(UUID.randomUUID())))
                .isInstanceOf(CalibrationParameterNotFoundException.class);
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("un patrón que no existe es 404 del patrón")
    void patronInexistente() {
        UUID fantasma = UUID.randomUUID();
        when(referencePort.findById(fantasma)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assign(asignar(idParametro, fantasma)))
                .isInstanceOf(ReferenceStandardNotFoundException.class);
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("un patrón retirado no se añade, pero el que ya estaba puede quedarse")
    void patronRetirado() {
        ReferenceStandard retirado = patron(false);
        when(referencePort.findById(retirado.getId())).thenReturn(Optional.of(retirado));

        assertThatThrownBy(() -> service.assign(asignar(idParametro, retirado.getId())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        verify(standardsPort, never()).save(any());

        when(standardsPort.findByParameter(idParametro))
                .thenReturn(CalibrationParameterStandards.rehydrate(idParametro, List.of(retirado.getId())));

        assertThat(service.assign(asignar(idParametro, retirado.getId())).getPatrones())
                .containsExactly(retirado.getId());
    }

    @Test
    @DisplayName("asignar lo que ya había no guarda ni publica nada")
    void sinCambios() {
        ReferenceStandard pesas = patron(true);
        when(referencePort.findById(pesas.getId())).thenReturn(Optional.of(pesas));
        when(standardsPort.findByParameter(idParametro))
                .thenReturn(CalibrationParameterStandards.rehydrate(idParametro, List.of(pesas.getId())));

        service.assign(asignar(idParametro, pesas.getId()));

        verify(standardsPort, never()).save(any());
        verify(dispatcher, never()).dispatchAll(any());
    }

    @Test
    @DisplayName("más patrones que el tope se rechazan antes de consultar uno solo")
    void topeDePatrones() {
        List<UUID> cientoUno = java.util.stream.Stream.generate(UUID::randomUUID).limit(101).toList();

        assertThatThrownBy(() -> service.assign(
                        new AssignCalibrationParameterStandardsCommand(plantilla.getId(), idParametro, cientoUno)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100 patrones");
        verify(referencePort, never()).findById(any());
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("la lectura pide una entrada por parámetro vigente de la plantilla")
    void lectura() {
        when(standardsPort.findByParameters(List.of(idParametro)))
                .thenReturn(List.of(CalibrationParameterStandards.empty(idParametro)));

        assertThat(service.standardsOf(idTipo)).singleElement()
                .satisfies(p -> assertThat(p.getIdParametro()).isEqualTo(idParametro));
    }

    @Test
    @DisplayName("con la plantilla ya leída pide las de sus parámetros sin volver a leer el tipo ni la plantilla")
    void lecturaConLaPlantilla() {
        when(standardsPort.findByParameters(List.of(idParametro)))
                .thenReturn(List.of(CalibrationParameterStandards.empty(idParametro)));

        assertThat(service.standardsOfTemplate(plantilla)).singleElement()
                .satisfies(p -> assertThat(p.getIdParametro()).isEqualTo(idParametro));
        verify(typePort, never()).findById(any());
        verify(templatePort, never()).findByType(any());
    }
}
