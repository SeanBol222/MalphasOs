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
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.CalibrationTemplateService;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.math.BigDecimal;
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
 * Las reglas que el servicio de la plantilla de calibración comprueba fuera del agregado: el tipo y las
 * unidades. Cada guarda se prueba con el camino que guardaría estubado como si fuera a funcionar —el
 * almacén devuelve la plantilla y guarda lo que recibe—, y se verifica que no se guardó nada.
 */
@ExtendWith(MockitoExtension.class)
class CalibrationTemplateServiceTest {

    private static final String METODO = "Comparación directa";

    @Mock private CalibrationTemplatePersistencePort templatePort;
    @Mock private EquipmentTypePersistencePort typePort;
    @Mock private MetrologyCatalogPersistencePort metrologyPort;
    @Mock private CalibrationParameterStandardsPersistencePort standardsPort;
    @Mock private EventDispatcherPort dispatcher;

    @InjectMocks private CalibrationTemplateService service;

    private final UUID idTipo = UUID.randomUUID();
    private final UUID idUnidad = UUID.randomUUID();
    private CalibrationTemplate vacia;

    @BeforeEach
    void unTipoSinPlantilla() {
        vacia = CalibrationTemplate.empty(idTipo);
        lenient().when(typePort.findById(idTipo)).thenReturn(Optional.of(tipo(true)));
        lenient().when(metrologyPort.findUnitById(idUnidad)).thenReturn(Optional.of(unidad(idUnidad, true)));
        lenient().when(templatePort.findByType(idTipo)).thenReturn(vacia);
        lenient().when(templatePort.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private EquipmentType tipo(boolean activo) {
        return EquipmentType.rehydrate(idTipo, "Termohigrometro", "D", "C", "E", null, null, List.of(), activo);
    }

    private static MeasurementUnit unidad(UUID id, boolean activa) {
        return new MeasurementUnit(id, UUID.randomUUID(), "°C", "grado Celsius", activa);
    }

    private ParameterDraft parametro(UUID id, UUID unidad) {
        return new ParameterDraft(id, "Temperatura", unidad, false, List.of(new TestDraft(
                CalibrationShape.EXACTITUD, null, null,
                List.of(new PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"), false)))));
    }

    private DeclareCalibrationTemplateCommand declarar(ParameterDraft... parametros) {
        return new DeclareCalibrationTemplateCommand(idTipo, METODO, List.of(parametros));
    }

    @Test
    @DisplayName("con tipo y unidad vigentes se guarda y se publica un evento")
    void declaraYPublica() {
        CalibrationTemplate guardada = service.declare(declarar(parametro(null, idUnidad)));

        assertThat(guardada.getParametros()).singleElement()
                .satisfies(parametro -> assertThat(parametro.idUnidad()).isEqualTo(idUnidad));
        verify(templatePort).save(any());
        verify(dispatcher).dispatchAll(any());
    }

    @Test
    @DisplayName("un tipo que no existe es 404 del tipo, en la lectura y en la escritura")
    void tipoInexistente() {
        UUID otro = UUID.randomUUID();
        when(typePort.findById(otro)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.templateOf(otro)).isInstanceOf(EquipmentTypeNotFoundException.class);
        assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(otro, METODO, List.of())))
                .isInstanceOf(EquipmentTypeNotFoundException.class);
        verify(templatePort, never()).save(any());
    }

    @Test
    @DisplayName("a un tipo retirado no se le declara plantilla, ni siquiera para retirársela")
    void tipoRetirado() {
        when(typePort.findById(idTipo)).thenReturn(Optional.of(tipo(false)));

        assertThatThrownBy(() -> service.declare(declarar(parametro(null, idUnidad))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        verify(templatePort, never()).save(any());
        verify(dispatcher, never()).dispatchAll(any());
    }

    @Test
    @DisplayName("la lectura de un tipo sin plantilla es una vacía")
    void lecturaVacia() {
        assertThat(service.templateOf(idTipo).declarada()).isFalse();
    }

    @Test
    @DisplayName("una unidad que no existe es 404 de la unidad")
    void unidadInexistente() {
        UUID fantasma = UUID.randomUUID();
        when(metrologyPort.findUnitById(fantasma)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.declare(declarar(parametro(null, fantasma))))
                .isInstanceOf(MeasurementUnitNotFoundException.class);
        verify(templatePort, never()).save(any());
    }

    @Test
    @DisplayName("una unidad retirada no se elige para un parámetro")
    void unidadRetirada() {
        UUID retirada = UUID.randomUUID();
        when(metrologyPort.findUnitById(retirada)).thenReturn(Optional.of(unidad(retirada, false)));

        assertThatThrownBy(() -> service.declare(declarar(parametro(null, retirada))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
        verify(templatePort, never()).save(any());
    }

    @Test
    @DisplayName("una unidad retirada que el parámetro ya tenía puede seguir, y solo en ese parámetro")
    void unidadRetiradaQueYaTenia() {
        UUID retirada = UUID.randomUUID();
        CalibrationTemplate conRetirada = CalibrationTemplate.empty(idTipo);
        when(metrologyPort.findUnitById(retirada)).thenReturn(Optional.of(unidad(retirada, false)));
        conRetirada.declare(METODO, List.of(parametro(null, retirada)));
        conRetirada.pullEvents();
        UUID parametroId = conRetirada.getParametros().getFirst().id();
        when(templatePort.findByType(idTipo)).thenReturn(conRetirada);

        // El mismo parámetro, con su identificador y su unidad de siempre, pero otro nombre: pasa.
        ParameterDraft renombrado = new ParameterDraft(parametroId, "Temp", retirada, false,
                conRetirada.getParametros().getFirst().pruebas().stream()
                        .map(prueba -> new TestDraft(prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                prueba.puntos().stream()
                                        .map(punto -> new PointDraft(
                                                punto.valor(), punto.posicion(), punto.emp(), punto.empInterpolado()))
                                        .toList()))
                        .toList());
        assertThat(service.declare(declarar(renombrado)).getParametros().getFirst().nombre()).isEqualTo("Temp");

        // Un parámetro nuevo con esa misma unidad retirada no pasa.
        assertThatThrownBy(() -> service.declare(declarar(renombrado, parametro(null, retirada))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
    }

    @Test
    @DisplayName("un identificador de parámetro ajeno es 404 del parámetro y no se guarda")
    void parametroAjeno() {
        assertThatThrownBy(() -> service.declare(declarar(parametro(UUID.randomUUID(), idUnidad))))
                .isInstanceOf(CalibrationParameterNotFoundException.class);
        verify(templatePort, never()).save(any());
    }

    @Test
    @DisplayName("pedir lo que ya hay no guarda ni publica nada")
    void sinCambios() {
        CalibrationTemplate existente = CalibrationTemplate.empty(idTipo);
        existente.declare(METODO, List.of(parametro(null, idUnidad)));
        existente.pullEvents();
        ParameterDraft igual = new ParameterDraft(existente.getParametros().getFirst().id(), "Temperatura", idUnidad,
                false, List.of(new TestDraft(CalibrationShape.EXACTITUD, 1, null,
                        List.of(new PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"), false)))));
        when(templatePort.findByType(idTipo)).thenReturn(existente);

        service.declare(declarar(igual));

        verify(templatePort, never()).save(any());
        verify(dispatcher, never()).dispatchAll(any());
    }

    private CalibrationTemplate conUnParametro(UUID idUnidadDeAntes) {
        CalibrationTemplate existente = CalibrationTemplate.empty(idTipo);
        existente.declare(METODO, List.of(parametro(null, idUnidadDeAntes)));
        existente.pullEvents();
        when(templatePort.findByType(idTipo)).thenReturn(existente);

        return existente;
    }

    private ParameterDraft elMismoConOtraUnidad(CalibrationTemplate existente, UUID nuevaUnidad) {
        return new ParameterDraft(existente.getParametros().getFirst().id(), "Temperatura", nuevaUnidad, false,
                List.of(new TestDraft(CalibrationShape.EXACTITUD, 1, null,
                        List.of(new PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"), false)))));
    }

    @Test
    @DisplayName("con otra unidad se vacían, por su agregado y con sus eventos, los patrones admitidos del parámetro")
    void otraUnidadVaciaLosPatrones() {
        UUID deAntes = UUID.randomUUID();
        CalibrationTemplate existente = conUnParametro(deAntes);
        UUID parametro = existente.getParametros().getFirst().id();
        UUID patron = UUID.randomUUID();
        when(standardsPort.findByParameter(parametro))
                .thenReturn(CalibrationParameterStandards.rehydrate(parametro, List.of(patron)));
        when(standardsPort.save(any())).thenAnswer(i -> i.getArgument(0));

        service.declare(declarar(elMismoConOtraUnidad(existente, idUnidad)));

        org.mockito.ArgumentCaptor<CalibrationParameterStandards> guardados =
                org.mockito.ArgumentCaptor.forClass(CalibrationParameterStandards.class);
        verify(standardsPort).save(guardados.capture());
        assertThat(guardados.getValue().getIdParametro()).isEqualTo(parametro);
        assertThat(guardados.getValue().getPatrones()).isEmpty();
        verify(dispatcher, org.mockito.Mockito.times(2)).dispatchAll(any());
    }

    @Test
    @DisplayName("un parámetro que cambia de unidad y no tenía patrones no guarda ni publica nada por ellos")
    void otraUnidadSinPatrones() {
        UUID deAntes = UUID.randomUUID();
        CalibrationTemplate existente = conUnParametro(deAntes);
        UUID parametro = existente.getParametros().getFirst().id();
        when(standardsPort.findByParameter(parametro)).thenReturn(CalibrationParameterStandards.empty(parametro));

        service.declare(declarar(elMismoConOtraUnidad(existente, idUnidad)));

        verify(standardsPort, never()).save(any());
        verify(dispatcher, org.mockito.Mockito.times(1)).dispatchAll(any());
    }

    @Test
    @DisplayName("sin cambio de unidad no se toca a los patrones")
    void mismaUnidadNoTocaLosPatrones() {
        CalibrationTemplate existente = conUnParametro(idUnidad);

        service.declare(declarar(elMismoConOtraUnidad(existente, idUnidad)));

        verify(standardsPort, never()).findByParameter(any());
        verify(standardsPort, never()).save(any());
    }

    @Test
    @DisplayName("más parámetros que el tope se rechazan antes de consultar una sola unidad")
    void topeDeParametros() {
        List<ParameterDraft> cincuentaYUno = java.util.stream.Stream.generate(() -> parametro(null, idUnidad))
                .limit(51).toList();

        assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(idTipo, METODO, cincuentaYUno)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("50 parámetros");
        verify(metrologyPort, never()).findUnitById(any());
        verify(templatePort, never()).save(any());
    }

    @Test
    @DisplayName("retirar una plantilla que no existe no guarda ni publica nada")
    void retirarLaVacia() {
        service.declare(new DeclareCalibrationTemplateCommand(idTipo, null, List.of()));

        verify(templatePort, never()).save(any());
    }
}
