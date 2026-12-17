package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationDraftsPort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.CalibrationTemplateService;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateTypeInOpenReportsException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Las reglas que el servicio de las calibraciones comprueba fuera del agregado (V75): el nombre libre, las unidades
 * de la familia, los tipos que existen y están vigentes, los borradores abiertos con datos (E6) y el movimiento de
 * un tipo entre calibraciones (E5). Cada guarda se prueba con el camino que guardaría estubado como si fuera a
 * funcionar —el almacén devuelve la calibración y guarda lo que recibe—, y se verifica que no se guardó nada.
 */
@ExtendWith(MockitoExtension.class)
class CalibrationTemplateServiceTest {

    private static final String METODO = "Comparación directa";
    private static final String NOMBRE = "Termohigrómetro digital";

    @Mock private CalibrationTemplatePersistencePort templatePort;
    @Mock private EquipmentTypePersistencePort typePort;
    @Mock private MetrologyCatalogPersistencePort metrologyPort;
    @Mock private CalibrationParameterStandardsPersistencePort standardsPort;
    @Mock private CalibrationDraftsPort draftsPort;
    @Mock private ReferenceStandardPersistencePort referenceStandardPort;
    @Mock private EventDispatcherPort dispatcher;

    @InjectMocks private CalibrationTemplateService service;

    private final UUID idTipo = UUID.randomUUID();
    private final UUID celsius = UUID.randomUUID();
    private final UUID kilogramo = UUID.randomUUID();
    private final UUID milimetroDeMercurio = UUID.randomUUID();
    private final UUID temperatura = UUID.randomUUID();
    private final UUID masa = UUID.randomUUID();
    private final UUID presion = UUID.randomUUID();

    /** Las calibraciones que el almacén conoce, para saber de quién es cada tipo como lo diría la base. */
    private final List<CalibrationTemplate> registradas = new ArrayList<>();

    @BeforeEach
    void unCatalogo() {
        lenient().when(typePort.findById(idTipo)).thenReturn(Optional.of(tipo(idTipo, "Termohigrometro", true)));
        lenient().when(typePort.findAllById(anyCollection())).thenAnswer(i -> ((Collection<?>) i.getArgument(0))
                .stream().map(id -> typePort.findById((UUID) id)).flatMap(Optional::stream).toList());
        lenient().when(metrologyPort.findUnitById(celsius))
                .thenReturn(Optional.of(new MeasurementUnit(celsius, temperatura, "°C", "grado Celsius", true)));
        lenient().when(metrologyPort.findUnitById(kilogramo))
                .thenReturn(Optional.of(new MeasurementUnit(kilogramo, masa, "kg", "kilogramo", true)));
        lenient().when(metrologyPort.findUnitById(milimetroDeMercurio)).thenReturn(Optional.of(
                new MeasurementUnit(milimetroDeMercurio, presion, "mmHg", "milímetro de mercurio", true)));
        lenient().when(metrologyPort.findMagnitudeById(temperatura))
                .thenReturn(Optional.of(new Magnitude(temperatura, "temperatura", "Temperatura", true)));
        lenient().when(metrologyPort.findMagnitudeById(masa))
                .thenReturn(Optional.of(new Magnitude(masa, "masa", "Masa", true)));
        lenient().when(metrologyPort.findMagnitudeById(presion))
                .thenReturn(Optional.of(new Magnitude(presion, "presion", "Presión", true)));
        lenient().when(templatePort.findActiveIdByName(any())).thenReturn(Optional.empty());
        lenient().when(templatePort.findByType(any())).thenReturn(Optional.empty());
        lenient().when(templatePort.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(templatePort.saveAssociation(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(templatePort.ownersOf(any())).thenAnswer(i -> {
            Collection<?> tipos = i.getArgument(0);
            Map<UUID, UUID> duenas = new HashMap<>();
            for (CalibrationTemplate plantilla : registradas) {
                plantilla.getTipos().stream().filter(tipos::contains).forEach(tipo -> duenas.put(tipo, plantilla.getId()));
            }
            return duenas;
        });
        lenient().when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of());
        lenient().when(standardsPort.findByParameters(any())).thenAnswer(i -> ((Collection<?>) i.getArgument(0))
                .stream().map(id -> CalibrationParameterStandards.empty((UUID) id)).toList());
    }

    private static EquipmentType tipo(UUID id, String nombre, boolean activo) {
        return EquipmentType.rehydrate(id, nombre, "D", "C", "E", null, null, List.of(), activo);
    }

    private UUID otroTipo(String nombre, boolean activo) {
        UUID id = UUID.randomUUID();
        lenient().when(typePort.findById(id)).thenReturn(Optional.of(tipo(id, nombre, activo)));

        return id;
    }

    private static ParameterDraft parametro(String nombre, UUID unidad) {
        return new ParameterDraft(null, nombre, unidad, false, List.of(new TestDraft(
                CalibrationShape.EXACTITUD, null, null,
                List.of(new PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"), false)))));
    }

    /** El parámetro como está, para volver a declararlo igual, con otra unidad si se pide. */
    private static ParameterDraft comoEsta(CalibrationTemplate plantilla, UUID unidad) {
        var actual = plantilla.getParametros().getFirst();

        return new ParameterDraft(actual.id(), actual.nombre(), unidad, actual.resolucionEnCero(),
                actual.pruebas().stream()
                        .map(prueba -> new TestDraft(prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                prueba.puntos().stream()
                                        .map(punto -> new PointDraft(
                                                punto.valor(), punto.posicion(), punto.emp(), punto.empInterpolado()))
                                        .toList()))
                        .toList());
    }

    /** Una calibración de termometría guardada, con un parámetro de temperatura y esos tipos. */
    private CalibrationTemplate guardada(UUID unidad, UUID... tipos) {
        CalibrationTemplate plantilla = CalibrationTemplate.create(
                NOMBRE, CalibrationFamily.TERMOMETRIA, METODO, List.of(parametro("Temperatura", unidad)));
        plantilla.assignTypes(List.of(tipos));
        plantilla.pullEvents();
        registrar(plantilla);
        for (UUID tipo : tipos) {
            lenient().when(templatePort.findByType(tipo)).thenReturn(Optional.of(plantilla));
        }

        return plantilla;
    }

    private CreateCalibrationTemplateCommand crear(CalibrationFamily familia, ParameterDraft... parametros) {
        return new CreateCalibrationTemplateCommand(NOMBRE, familia, METODO, List.of(parametros));
    }

    private static ReferenceStandard patron(UUID id, boolean activo) {
        return ReferenceStandard.rehydrate(id, "Pesas", null, "S-" + id, "C-1", LocalDate.of(2027, 1, 1),
                ReferenceStandardSheet.VACIA, activo, List.of());
    }

    /** El almacén la devuelve, con o sin bloqueo, y la cuenta al decir de quién es cada tipo. */
    private void registrar(CalibrationTemplate plantilla) {
        registradas.add(plantilla);
        lenient().when(templatePort.findById(plantilla.getId())).thenReturn(Optional.of(plantilla));
        lenient().when(templatePort.findByIdForUpdate(plantilla.getId())).thenReturn(Optional.of(plantilla));
    }

    @Nested
    @DisplayName("la de un tipo")
    class DeUnTipo {

        @Test
        @DisplayName("un tipo que no existe es 404 del tipo")
        void tipoInexistente() {
            UUID otro = UUID.randomUUID();
            when(typePort.findById(otro)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.templateOf(otro)).isInstanceOf(EquipmentTypeNotFoundException.class);
            assertThatThrownBy(() -> service.detailOfType(otro)).isInstanceOf(EquipmentTypeNotFoundException.class);
        }

        @Test
        @DisplayName("un tipo sin calibración tiene la «sin declarar» (regla 7)")
        void sinCalibracion() {
            CalibrationTemplate sinDeclarar = service.templateOf(idTipo);

            assertThat(sinDeclarar.declarada()).isFalse();
            assertThat(sinDeclarar.getId()).isNull();
            assertThat(service.detailOfType(idTipo).tipos()).isEmpty();
        }

        @Test
        @DisplayName("un tipo con calibración tiene la suya, con los nombres de sus tipos por orden alfabético")
        void conCalibracion() {
            UUID otro = otroTipo("Termometro infrarrojo", true);
            CalibrationTemplate plantilla = guardada(celsius, idTipo, otro);

            assertThat(service.templateOf(idTipo)).isSameAs(plantilla);
            assertThat(service.detailOfType(idTipo).tipos()).extracting(CalibrationTemplateDetail.TypeRef::nombre)
                    .containsExactly("Termohigrometro", "Termometro infrarrojo");
        }
    }

    @Nested
    @DisplayName("crear")
    class Crear {

        @Test
        @DisplayName("con nombre libre y unidades de la familia se guarda y se publica su evento")
        void creaYPublica() {
            CalibrationTemplateDetail creada = service.create(crear(CalibrationFamily.BALANZAS,
                    parametro("Masa", kilogramo)));

            assertThat(creada.plantilla().getFamilia()).isEqualTo(CalibrationFamily.BALANZAS);
            assertThat(creada.plantilla().getTipos()).isEmpty();
            verify(templatePort).save(any());
            verify(dispatcher).dispatchAll(any());
        }

        @Test
        @DisplayName("un nombre que tiene otra vigente es 409 y no se guarda (regla 3)")
        void nombreTomado() {
            when(templatePort.findActiveIdByName(NOMBRE)).thenReturn(Optional.of(UUID.randomUUID()));

            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.TERMOMETRIA,
                            parametro("Temperatura", celsius))))
                    .isInstanceOf(CalibrationTemplateNameTakenException.class);
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("se busca el nombre sin los espacios de los bordes")
        void nombreRecortado() {
            when(templatePort.findActiveIdByName(NOMBRE)).thenReturn(Optional.of(UUID.randomUUID()));

            assertThatThrownBy(() -> service.create(new CreateCalibrationTemplateCommand("  " + NOMBRE + " ",
                            CalibrationFamily.TERMOMETRIA, METODO, List.of(parametro("Temperatura", celsius)))))
                    .isInstanceOf(CalibrationTemplateNameTakenException.class);
        }

        @Test
        @DisplayName("una unidad de otra magnitud que las de la familia es 400 (regla 4)")
        void unidadDeOtraMagnitud() {
            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.BALANZAS, parametro("Masa", celsius))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La unidad «°C» no es de una magnitud de «Balanzas, básculas y grameras»: no se elige"
                            + " para «Masa»");
            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.TERMOMETRIA,
                            parametro("Temperatura", kilogramo))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kg");
            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.TERMOMETRIA,
                            parametro("Presion", milimetroDeMercurio))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mmHg");
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("una unidad que no existe es 404 de la unidad")
        void unidadInexistente() {
            UUID fantasma = UUID.randomUUID();
            when(metrologyPort.findUnitById(fantasma)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.TERMOMETRIA,
                            parametro("Temperatura", fantasma))))
                    .isInstanceOf(MeasurementUnitNotFoundException.class);
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("una unidad retirada no se elige para un parámetro nuevo")
        void unidadRetirada() {
            UUID fahrenheit = UUID.randomUUID();
            when(metrologyPort.findUnitById(fahrenheit))
                    .thenReturn(Optional.of(new MeasurementUnit(fahrenheit, temperatura, "°F", "grado Fahrenheit", false)));

            assertThatThrownBy(() -> service.create(crear(CalibrationFamily.TERMOMETRIA,
                            parametro("Temperatura", fahrenheit))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("sin familia es 400")
        void sinFamilia() {
            assertThatThrownBy(() -> service.create(crear(null, parametro("Temperatura", celsius))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("familia");
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("más parámetros que el tope se rechazan antes de consultar una sola unidad (regla 10)")
        void topeDeParametros() {
            List<ParameterDraft> cincuentaYUno = Stream.generate(() -> parametro("Temperatura", celsius))
                    .limit(51).toList();

            assertThatThrownBy(() -> service.create(new CreateCalibrationTemplateCommand(NOMBRE,
                            CalibrationFamily.TERMOMETRIA, METODO, cincuentaYUno)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Una calibración tiene como mucho 50 parámetros");
            verify(metrologyPort, never()).findUnitById(any());
            verify(templatePort, never()).save(any());
        }
    }

    @Nested
    @DisplayName("declarar")
    class Declarar {

        @Test
        @DisplayName("lee la calibración bloqueada antes de comprobar nada, y no escribe sus tipos ni si está vigente")
        void bloqueaYNoTocaLaAsociacion() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, "Otro método",
                    List.of(comoEsta(plantilla, celsius))));

            InOrder orden = inOrder(templatePort);
            orden.verify(templatePort).findByIdForUpdate(plantilla.getId());
            orden.verify(templatePort).findActiveIdByName(NOMBRE);
            orden.verify(templatePort).save(plantilla);
            verify(templatePort, never()).findById(any());
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("una que no existe es 404 de la calibración")
        void inexistente() {
            UUID fantasma = UUID.randomUUID();
            when(templatePort.findByIdForUpdate(fantasma)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(fantasma, NOMBRE, METODO,
                            List.of(parametro("Temperatura", celsius)))))
                    .isInstanceOf(CalibrationTemplateNotFoundException.class);
        }

        @Test
        @DisplayName("una retirada es 400 y no se guarda (regla 6)")
        void retirada() {
            CalibrationTemplate plantilla = guardada(celsius);
            plantilla.retire();
            plantilla.pullEvents();

            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE,
                            METODO, List.of(comoEsta(plantilla, celsius)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("una lista de parámetros vacía es 400: ya no retira (regla 5)")
        void listaVacia() {
            CalibrationTemplate plantilla = guardada(celsius);

            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE,
                            METODO, List.of())))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos un parámetro");
            assertThat(plantilla.isEstadoActivo()).isTrue();
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("su propio nombre no choca consigo misma; el de otra vigente es 409")
        void nombre() {
            CalibrationTemplate plantilla = guardada(celsius);
            when(templatePort.findActiveIdByName(NOMBRE)).thenReturn(Optional.of(plantilla.getId()));
            when(templatePort.findActiveIdByName("Otra")).thenReturn(Optional.of(UUID.randomUUID()));

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, "Otro método",
                    List.of(comoEsta(plantilla, celsius))));
            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), "Otra",
                            METODO, List.of(comoEsta(plantilla, celsius)))))
                    .isInstanceOf(CalibrationTemplateNameTakenException.class);
            verify(templatePort, times(1)).save(any());
        }

        @Test
        @DisplayName("una unidad de otra magnitud que la de la familia es 400 también al declarar")
        void unidadDeOtraFamilia() {
            CalibrationTemplate plantilla = guardada(celsius);

            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE,
                            METODO, List.of(comoEsta(plantilla, kilogramo)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kg");
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("una unidad retirada que el parámetro ya tenía puede seguir, y solo en ese parámetro")
        void unidadRetiradaQueYaTenia() {
            UUID fahrenheit = UUID.randomUUID();
            when(metrologyPort.findUnitById(fahrenheit))
                    .thenReturn(Optional.of(new MeasurementUnit(fahrenheit, temperatura, "°F", "grado Fahrenheit", false)));
            CalibrationTemplate plantilla = CalibrationTemplate.create(NOMBRE, CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", fahrenheit)));
            plantilla.pullEvents();
            registrar(plantilla);
            ParameterDraft igual = comoEsta(plantilla, fahrenheit);

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, "Otro método",
                    List.of(igual)));
            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE,
                            METODO, List.of(igual, parametro("Temperatura 2", fahrenheit)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
        }

        @Test
        @DisplayName("un identificador de parámetro ajeno es 404 del parámetro y no se guarda")
        void parametroAjeno() {
            CalibrationTemplate plantilla = guardada(celsius);
            ParameterDraft ajeno = new ParameterDraft(UUID.randomUUID(), "Temperatura", celsius, false,
                    parametro("Temperatura", celsius).pruebas());

            assertThatThrownBy(() -> service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE,
                            METODO, List.of(ajeno))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class);
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("pedir lo que ya hay no guarda ni publica nada")
        void sinCambios() {
            CalibrationTemplate plantilla = guardada(celsius);

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, METODO,
                    List.of(comoEsta(plantilla, celsius))));

            verify(templatePort, never()).save(any());
            verify(dispatcher, never()).dispatchAll(any());
        }

        @Test
        @DisplayName("con otra unidad se vacían, por su agregado y con sus eventos, los patrones admitidos del parámetro")
        void otraUnidadVaciaLosPatrones() {
            UUID fahrenheit = UUID.randomUUID();
            when(metrologyPort.findUnitById(fahrenheit))
                    .thenReturn(Optional.of(new MeasurementUnit(fahrenheit, temperatura, "°F", "grado Fahrenheit", true)));
            CalibrationTemplate plantilla = guardada(celsius);
            UUID parametro = plantilla.getParametros().getFirst().id();
            when(standardsPort.findByParameter(parametro))
                    .thenReturn(CalibrationParameterStandards.rehydrate(parametro, List.of(UUID.randomUUID())));
            when(standardsPort.save(any())).thenAnswer(i -> i.getArgument(0));

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, METODO,
                    List.of(comoEsta(plantilla, fahrenheit))));

            ArgumentCaptor<CalibrationParameterStandards> guardados =
                    ArgumentCaptor.forClass(CalibrationParameterStandards.class);
            verify(standardsPort).save(guardados.capture());
            assertThat(guardados.getValue().getIdParametro()).isEqualTo(parametro);
            assertThat(guardados.getValue().getPatrones()).isEmpty();
            verify(dispatcher, times(2)).dispatchAll(any());
        }

        @Test
        @DisplayName("sin cambio de unidad no se toca a los patrones")
        void mismaUnidadNoTocaLosPatrones() {
            CalibrationTemplate plantilla = guardada(celsius);

            service.declare(new DeclareCalibrationTemplateCommand(plantilla.getId(), NOMBRE, "Otro método",
                    List.of(comoEsta(plantilla, celsius))));

            verify(standardsPort, never()).findByParameter(any());
            verify(standardsPort, never()).save(any());
        }
    }

    @Nested
    @DisplayName("retirar")
    class Retirar {

        @Test
        @DisplayName("lee la calibración bloqueada antes de mirar los borradores, y escribe solo la asociación")
        void bloquea() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);

            service.retire(new RetireCalibrationTemplateCommand(plantilla.getId()));

            InOrder orden = inOrder(templatePort, draftsPort);
            orden.verify(templatePort).findByIdForUpdate(plantilla.getId());
            orden.verify(draftsPort).openDraftsWithDataByType(any());
            orden.verify(templatePort).saveAssociation(plantilla);
            verify(templatePort, never()).findById(any());
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("sin borradores con datos se retira, deja sus tipos sin calibrar y se publica")
        void retira() {
            UUID otro = otroTipo("Termometro", true);
            CalibrationTemplate plantilla = guardada(celsius, idTipo, otro);

            service.retire(new RetireCalibrationTemplateCommand(plantilla.getId()));

            ArgumentCaptor<CalibrationTemplate> guardadas = ArgumentCaptor.forClass(CalibrationTemplate.class);
            verify(templatePort).saveAssociation(guardadas.capture());
            assertThat(guardadas.getValue().isEstadoActivo()).isFalse();
            assertThat(guardadas.getValue().getTipos()).isEmpty();
            verify(dispatcher).dispatchAll(any());
        }

        @Test
        @DisplayName("con borradores vacíos —sin datos— pasa (regla 2)")
        void conBorradoresVacios() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 0));

            service.retire(new RetireCalibrationTemplateCommand(plantilla.getId()));

            verify(templatePort).saveAssociation(any());
        }

        @Test
        @DisplayName("con borradores con datos en alguno de sus tipos es 409, nombrando el tipo y cuántos (E6)")
        void conBorradoresConDatos() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 2));

            assertThatThrownBy(() -> service.retire(new RetireCalibrationTemplateCommand(plantilla.getId())))
                    .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class)
                    .hasMessageContaining("Termohigrometro").hasMessageContaining("2 reportes");
            assertThat(plantilla.isEstadoActivo()).isTrue();
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("retirar una retirada no guarda nada ni mira los borradores (regla 6: 204 idempotente)")
        void idempotente() {
            CalibrationTemplate plantilla = guardada(celsius);
            plantilla.retire();
            plantilla.pullEvents();

            service.retire(new RetireCalibrationTemplateCommand(plantilla.getId()));

            verify(templatePort, never()).saveAssociation(any());
            verify(draftsPort, never()).openDraftsWithDataByType(any());
        }

        @Test
        @DisplayName("una que no existe es 404")
        void inexistente() {
            UUID fantasma = UUID.randomUUID();
            when(templatePort.findByIdForUpdate(fantasma)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.retire(new RetireCalibrationTemplateCommand(fantasma)))
                    .isInstanceOf(CalibrationTemplateNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("duplicar")
    class Duplicar {

        @Test
        @DisplayName("lee la original bloqueada antes de comprobar el nombre, y la copia no escribe asociación")
        void bloqueaLaOriginal() {
            CalibrationTemplate original = guardada(celsius, idTipo);

            service.copy(new CopyCalibrationTemplateCommand(original.getId(), "Termohigrómetro de pared"));

            InOrder orden = inOrder(templatePort);
            orden.verify(templatePort).findByIdForUpdate(original.getId());
            orden.verify(templatePort).findActiveIdByName("Termohigrómetro de pared");
            orden.verify(templatePort).save(any());
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("la copia se guarda sin tipos y trae los patrones admitidos de cada parámetro (regla 8)")
        void copiaConPatrones() {
            CalibrationTemplate original = guardada(celsius, idTipo);
            UUID parametro = original.getParametros().getFirst().id();
            UUID patronA = UUID.randomUUID();
            UUID patronB = UUID.randomUUID();
            when(standardsPort.findByParameters(List.of(parametro)))
                    .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(patronA, patronB))));
            when(standardsPort.save(any())).thenAnswer(i -> i.getArgument(0));
            when(referenceStandardPort.findById(patronA)).thenReturn(Optional.of(patron(patronA, true)));
            when(referenceStandardPort.findById(patronB)).thenReturn(Optional.of(patron(patronB, true)));

            CalibrationTemplateDetail copia = service.copy(new CopyCalibrationTemplateCommand(original.getId(),
                    "Termohigrómetro de pared"));

            assertThat(copia.plantilla().getId()).isNotEqualTo(original.getId());
            assertThat(copia.plantilla().getTipos()).isEmpty();
            ArgumentCaptor<CalibrationParameterStandards> patrones =
                    ArgumentCaptor.forClass(CalibrationParameterStandards.class);
            verify(standardsPort).save(patrones.capture());
            assertThat(patrones.getValue().getIdParametro())
                    .isEqualTo(copia.plantilla().getParametros().getFirst().id()).isNotEqualTo(parametro);
            assertThat(patrones.getValue().getPatrones()).containsExactlyInAnyOrder(patronA, patronB);
            assertThat(original.getTipos()).containsExactly(idTipo);
        }

        @Test
        @DisplayName("la copia trae solo los patrones vigentes: un patrón retirado no se añade, tampoco al duplicar")
        void sinPatronesRetirados() {
            CalibrationTemplate original = guardada(celsius);
            UUID parametro = original.getParametros().getFirst().id();
            UUID vigente = UUID.randomUUID();
            UUID retirado = UUID.randomUUID();
            when(standardsPort.findByParameters(List.of(parametro)))
                    .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(vigente, retirado))));
            when(standardsPort.save(any())).thenAnswer(i -> i.getArgument(0));
            when(referenceStandardPort.findById(vigente)).thenReturn(Optional.of(patron(vigente, true)));
            when(referenceStandardPort.findById(retirado)).thenReturn(Optional.of(patron(retirado, false)));

            service.copy(new CopyCalibrationTemplateCommand(original.getId(), "Copia"));

            ArgumentCaptor<CalibrationParameterStandards> patrones =
                    ArgumentCaptor.forClass(CalibrationParameterStandards.class);
            verify(standardsPort).save(patrones.capture());
            assertThat(patrones.getValue().getPatrones()).containsExactly(vigente);
        }

        @Test
        @DisplayName("si todos sus patrones están retirados, el parámetro de la copia queda sin patrones")
        void todosRetirados() {
            CalibrationTemplate original = guardada(celsius);
            UUID parametro = original.getParametros().getFirst().id();
            UUID retirado = UUID.randomUUID();
            when(standardsPort.findByParameters(List.of(parametro)))
                    .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(retirado))));
            when(referenceStandardPort.findById(retirado)).thenReturn(Optional.of(patron(retirado, false)));

            service.copy(new CopyCalibrationTemplateCommand(original.getId(), "Copia"));

            verify(standardsPort, never()).save(any());
        }

        @Test
        @DisplayName("un nombre que tiene otra vigente es 409 y no se guarda nada")
        void nombreTomado() {
            CalibrationTemplate original = guardada(celsius);
            when(templatePort.findActiveIdByName(NOMBRE)).thenReturn(Optional.of(original.getId()));

            assertThatThrownBy(() -> service.copy(new CopyCalibrationTemplateCommand(original.getId(), NOMBRE)))
                    .isInstanceOf(CalibrationTemplateNameTakenException.class);
            verify(templatePort, never()).save(any());
        }

        @Test
        @DisplayName("una retirada no se duplica: 400")
        void retirada() {
            CalibrationTemplate original = guardada(celsius);
            original.retire();

            assertThatThrownBy(() -> service.copy(new CopyCalibrationTemplateCommand(original.getId(), "Copia")))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
            verify(templatePort, never()).save(any());
        }
    }

    @Nested
    @DisplayName("asociar tipos")
    class AsociarTipos {

        private AssignCalibrationTemplateTypesCommand asociar(CalibrationTemplate plantilla, UUID... tipos) {
            return new AssignCalibrationTemplateTypesCommand(plantilla.getId(), List.of(tipos));
        }

        @Test
        @DisplayName("bloquea esta y la dueña del tipo en orden de identificador antes de comprobar nada, y vuelve a"
                + " leer de quién es cada tipo con los bloqueos tomados")
        void bloqueaEnOrden() {
            CalibrationTemplate aquella = guardada(celsius, idTipo);
            CalibrationTemplate esta = CalibrationTemplate.create("Otra", CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", celsius)));
            esta.pullEvents();
            registrar(esta);
            UUID primera = aquella.getId().compareTo(esta.getId()) < 0 ? aquella.getId() : esta.getId();
            UUID segunda = primera.equals(aquella.getId()) ? esta.getId() : aquella.getId();

            service.assignTypes(asociar(esta, idTipo));

            InOrder orden = inOrder(templatePort, draftsPort, typePort);
            orden.verify(templatePort).ownersOf(List.of(idTipo));
            orden.verify(templatePort).findByIdForUpdate(primera);
            orden.verify(templatePort).findByIdForUpdate(segunda);
            orden.verify(templatePort).ownersOf(List.of(idTipo));
            orden.verify(typePort).findAllById(any());
            orden.verify(draftsPort).openDraftsWithDataByType(any());
            verify(templatePort, never()).findById(any());
        }

        @Test
        @DisplayName("si entretanto otra petición se llevó el tipo a una tercera, la bloquea también y lo saca de ella")
        void otraSeLoLlevoEntretanto() {
            CalibrationTemplate esta = guardada(celsius);
            CalibrationTemplate tercera = CalibrationTemplate.create("Tercera", CalibrationFamily.TERMOMETRIA,
                    METODO, List.of(parametro("Temperatura", celsius)));
            tercera.assignTypes(List.of(idTipo));
            tercera.pullEvents();
            registrar(tercera);
            when(templatePort.ownersOf(List.of(idTipo)))
                    .thenReturn(Map.of(), Map.of(idTipo, tercera.getId()));

            service.assignTypes(asociar(esta, idTipo));

            verify(templatePort).findByIdForUpdate(tercera.getId());
            assertThat(tercera.getTipos()).isEmpty();
            assertThat(esta.getTipos()).containsExactly(idTipo);
            ArgumentCaptor<CalibrationTemplate> guardadas = ArgumentCaptor.forClass(CalibrationTemplate.class);
            verify(templatePort, times(2)).saveAssociation(guardadas.capture());
            assertThat(guardadas.getAllValues()).containsExactly(tercera, esta);
        }

        @Test
        @DisplayName("un tipo nuevo entra y se guarda")
        void entra() {
            CalibrationTemplate plantilla = guardada(celsius);

            CalibrationTemplateDetail detalle = service.assignTypes(asociar(plantilla, idTipo));

            assertThat(detalle.plantilla().getTipos()).containsExactly(idTipo);
            assertThat(detalle.tipos()).extracting(CalibrationTemplateDetail.TypeRef::nombre)
                    .containsExactly("Termohigrometro");
            verify(templatePort).saveAssociation(plantilla);
        }

        @Test
        @DisplayName("un tipo que está en otra calibración se mueve: sale de aquella y entra en esta (regla 1, E5)")
        void mueve() {
            UUID otro = otroTipo("Termometro", true);
            CalibrationTemplate aquella = guardada(celsius, idTipo, otro);
            CalibrationTemplate esta = CalibrationTemplate.create("Otra", CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", celsius)));
            esta.pullEvents();
            registrar(esta);

            service.assignTypes(asociar(esta, idTipo));

            assertThat(aquella.getTipos()).containsExactly(otro);
            assertThat(esta.getTipos()).containsExactly(idTipo);
            ArgumentCaptor<CalibrationTemplate> guardadas = ArgumentCaptor.forClass(CalibrationTemplate.class);
            verify(templatePort, times(2)).saveAssociation(guardadas.capture());
            assertThat(guardadas.getAllValues()).containsExactly(aquella, esta);
        }

        @Test
        @DisplayName("un tipo que no existe es 404 del tipo y no se guarda")
        void tipoInexistente() {
            CalibrationTemplate plantilla = guardada(celsius);
            UUID fantasma = UUID.randomUUID();
            when(typePort.findById(fantasma)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla, fantasma)))
                    .isInstanceOf(EquipmentTypeNotFoundException.class);
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("un tipo retirado no entra, pero uno que ya estaba y se retiró sí puede salir")
        void tipoRetirado() {
            UUID retirado = otroTipo("Termometro de mercurio", false);
            CalibrationTemplate plantilla = guardada(celsius);

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla, retirado)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
            verify(templatePort, never()).saveAssociation(any());

            CalibrationTemplate conRetirado = guardada(celsius, retirado);
            service.assignTypes(asociar(conRetirado));
            assertThat(conRetirado.getTipos()).isEmpty();
        }

        @Test
        @DisplayName("un tipo que entra con borradores con datos es 409 (regla 2, E6)")
        void entraConBorradores() {
            CalibrationTemplate plantilla = guardada(celsius);
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 1));

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla, idTipo)))
                    .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class)
                    .hasMessageContaining("1 reporte abierto");
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("un tipo que sale con borradores con datos es 409 (regla 2, E6)")
        void saleConBorradores() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 3));

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla)))
                    .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class);
            assertThat(plantilla.getTipos()).containsExactly(idTipo);
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("un tipo que se mueve desde otra con borradores con datos es 409 y ninguna de las dos se guarda")
        void mueveConBorradores() {
            CalibrationTemplate aquella = guardada(celsius, idTipo);
            CalibrationTemplate esta = CalibrationTemplate.create("Otra", CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", celsius)));
            registrar(esta);
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 1));

            assertThatThrownBy(() -> service.assignTypes(asociar(esta, idTipo)))
                    .isInstanceOf(CalibrationTemplateTypeInOpenReportsException.class);
            assertThat(aquella.getTipos()).containsExactly(idTipo);
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("solo se miran los borradores de los tipos que cambian: los que se quedan no bloquean nada")
        void soloLosQueCambian() {
            UUID otro = otroTipo("Termometro", true);
            CalibrationTemplate plantilla = guardada(celsius, idTipo);
            lenient().when(draftsPort.openDraftsWithDataByType(any())).thenAnswer(i -> {
                Collection<?> pedidos = i.getArgument(0);
                return pedidos.contains(idTipo) ? Map.of(idTipo, 4) : Map.of();
            });

            service.assignTypes(asociar(plantilla, idTipo, otro));

            assertThat(plantilla.getTipos()).containsExactlyInAnyOrder(idTipo, otro);
        }

        @Test
        @DisplayName("el mismo conjunto no guarda nada")
        void mismoConjunto() {
            CalibrationTemplate plantilla = guardada(celsius, idTipo);

            service.assignTypes(asociar(plantilla, idTipo));

            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("una calibración retirada no recibe tipos: 400 (regla 6)")
        void retirada() {
            CalibrationTemplate plantilla = guardada(celsius);
            plantilla.retire();

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla, idTipo)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
        }

        @Test
        @DisplayName("más de 500 tipos se rechazan antes de consultar uno solo (regla 10)")
        void tope() {
            CalibrationTemplate plantilla = guardada(celsius);
            List<UUID> quinientosUno = Stream.generate(UUID::randomUUID).limit(501).toList();

            assertThatThrownBy(() -> service.assignTypes(
                            new AssignCalibrationTemplateTypesCommand(plantilla.getId(), quinientosUno)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("500");
            verify(typePort, never()).findAllById(any());
        }

        @Test
        @DisplayName("más de 500 tipos no se buscan en otras calibraciones ni bloquean ninguna: solo la propia")
        void topeSinBloquearDuenas() {
            CalibrationTemplate plantilla = guardada(celsius);
            List<UUID> quinientosUno = Stream.generate(UUID::randomUUID).limit(501).toList();

            assertThatThrownBy(() -> service.assignTypes(
                            new AssignCalibrationTemplateTypesCommand(plantilla.getId(), quinientosUno)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("500");
            // La lista larga no llega a la consulta de dueñas: sería un IN de quinientos y pico identificadores, y
            // bloquear calibraciones ajenas, solo para acabar en el mismo 400.
            verify(templatePort, never()).ownersOf(quinientosUno);
            verify(templatePort, times(1)).findByIdForUpdate(any());
        }

        @Test
        @DisplayName("un tipo repetido es 400 y no se guarda")
        void repetido() {
            CalibrationTemplate plantilla = guardada(celsius);

            assertThatThrownBy(() -> service.assignTypes(asociar(plantilla, idTipo, idTipo)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
            verify(templatePort, never()).saveAssociation(any());
        }

        @Test
        @DisplayName("un identificador nulo en la lista es 400")
        void nulo() {
            CalibrationTemplate plantilla = guardada(celsius);
            List<UUID> conNulo = new ArrayList<>();
            conNulo.add(null);

            assertThatThrownBy(() -> service.assignTypes(
                            new AssignCalibrationTemplateTypesCommand(plantilla.getId(), conNulo)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("identificador");
        }

        @Test
        @DisplayName("asociar tipos a una calibración que no existe es 404, no un error interno")
        void calibracionInexistente() {
            UUID fantasma = UUID.randomUUID();

            assertThatThrownBy(() -> service.assignTypes(new AssignCalibrationTemplateTypesCommand(fantasma, List.of())))
                    .isInstanceOf(CalibrationTemplateNotFoundException.class);
            verify(templatePort, never()).saveAssociation(any());
        }
    }

    @Nested
    @DisplayName("lecturas del catálogo")
    class Lecturas {

        @Test
        @DisplayName("la lista va por familia y por nombre, con el símbolo de cada unidad, sus tipos y los patrones"
                + " distintos")
        void lista() {
            CalibrationTemplate termometro = guardada(celsius, idTipo);
            CalibrationTemplate gramera = CalibrationTemplate.create("Gramera", CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa", kilogramo)));
            CalibrationTemplate bascula = CalibrationTemplate.create("Báscula de piso", CalibrationFamily.BALANZAS,
                    METODO, List.of(parametro("Masa", kilogramo)));
            when(templatePort.findAllActive()).thenReturn(List.of(termometro, gramera, bascula));
            UUID patron = UUID.randomUUID();
            UUID parametro = termometro.getParametros().getFirst().id();
            when(standardsPort.findByParameters(List.of(parametro)))
                    .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(patron))));

            List<CalibrationTemplateSummary> lista = service.list();

            assertThat(lista).extracting(CalibrationTemplateSummary::nombre)
                    .containsExactly("Báscula de piso", "Gramera", NOMBRE);
            assertThat(lista.get(2).parametros()).singleElement()
                    .satisfies(p -> assertThat(p.unidad()).isEqualTo("°C"));
            assertThat(lista.get(2).tipos()).extracting(CalibrationTemplateSummary.TypeName::nombre)
                    .containsExactly("Termohigrometro");
            assertThat(lista.get(2).patrones()).isEqualTo(1);
            assertThat(lista.get(0).patrones()).isZero();
        }

        @Test
        @DisplayName("la familia va antes que el nombre: una balanza llamada «Zeta» sale antes que un termómetro «Alfa»")
        void laFamiliaAntesQueElNombre() {
            CalibrationTemplate alfa = CalibrationTemplate.create("Alfa", CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", celsius)));
            CalibrationTemplate zeta = CalibrationTemplate.create("Zeta", CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa", kilogramo)));
            when(templatePort.findAllActive()).thenReturn(List.of(alfa, zeta));

            assertThat(service.list()).extracting(CalibrationTemplateSummary::nombre).containsExactly("Zeta", "Alfa");
        }

        @Test
        @DisplayName("los tipos para asociar: solo vigentes, por nombre, con su calibración y sus borradores con datos")
        void tiposParaAsociar() {
            UUID sinCalibracion = otroTipo("Balanza analitica", true);
            UUID retirado = otroTipo("Antiguo", false);
            CalibrationTemplate plantilla = guardada(celsius, idTipo);
            when(templatePort.findAllActive()).thenReturn(List.of(plantilla));
            when(typePort.findAll()).thenReturn(List.of(
                    tipo(idTipo, "Termohigrometro", true), tipo(sinCalibracion, "Balanza analitica", true),
                    tipo(retirado, "Antiguo", false)));
            when(draftsPort.openDraftsWithDataByType(any())).thenReturn(Map.of(idTipo, 2));

            List<EquipmentTypeForCalibration> tipos = service.typesForAssignment();

            assertThat(tipos).extracting(EquipmentTypeForCalibration::nombre)
                    .containsExactly("Balanza analitica", "Termohigrometro");
            assertThat(tipos.get(0).calibracion()).isNull();
            assertThat(tipos.get(0).borradoresAbiertos()).isZero();
            assertThat(tipos.get(1).calibracion().id()).isEqualTo(plantilla.getId());
            assertThat(tipos.get(1).calibracion().nombre()).isEqualTo(NOMBRE);
            assertThat(tipos.get(1).borradoresAbiertos()).isEqualTo(2);
        }

        @Test
        @DisplayName("una retirada se lee, con sus parámetros; una que no existe es 404")
        void leer() {
            CalibrationTemplate plantilla = guardada(celsius);
            plantilla.retire();
            UUID fantasma = UUID.randomUUID();
            when(templatePort.findById(fantasma)).thenReturn(Optional.empty());

            assertThat(service.get(plantilla.getId()).plantilla().isEstadoActivo()).isFalse();
            assertThatThrownBy(() -> service.get(fantasma)).isInstanceOf(CalibrationTemplateNotFoundException.class);
        }
    }
}
