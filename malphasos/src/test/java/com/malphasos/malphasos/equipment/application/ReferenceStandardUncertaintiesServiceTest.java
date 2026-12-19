package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.ReferenceStandardService;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeclareStandardUncertaintiesCommand;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Las incertidumbres del certificado de un patrón (V70): las reglas que el servicio comprueba fuera del
 * agregado —que el patrón y la unidad existan— y que no guarda ni publica lo que no cambió.
 */
@ExtendWith(MockitoExtension.class)
class ReferenceStandardUncertaintiesServiceTest {

    @Mock private ReferenceStandardPersistencePort persistencia;
    @Mock private MetrologyCatalogPersistencePort metrologia;
    @Mock private EventDispatcherPort eventos;
    // V77: el certificado que sale al cambiar el número pasa a los anteriores, con la hora de la aplicación.
    @Mock private PreviousCertificatePort anteriores;
    @Spy private Clock reloj = Clock.fixed(Instant.parse("2026-12-19T15:00:00Z"), ZoneId.of("America/Bogota"));

    @InjectMocks private ReferenceStandardService servicio;

    private final UUID unidad = UUID.randomUUID();
    private ReferenceStandard patron;

    @BeforeEach
    void unPatron() {
        patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "SN-1", "CAL-1",
                LocalDate.of(2027, 3, 31), ReferenceStandardSheet.VACIA, true, List.of());
        lenient().when(persistencia.findById(patron.getId())).thenReturn(Optional.of(patron));
        lenient().when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(metrologia.findUnitById(unidad)).thenReturn(Optional.of(unidad(unidad, true)));
    }

    private static MeasurementUnit unidad(UUID id, boolean activa) {
        return new MeasurementUnit(id, UUID.randomUUID(), "g", "gramo", activa);
    }

    private DeclareStandardUncertaintiesCommand declarar(UUID idUnidad) {
        return new DeclareStandardUncertaintiesCommand(patron.getId(),
                List.of(new StandardUncertainty(idUnidad, new BigDecimal("0.1"), new BigDecimal("2"))));
    }

    @Test
    @DisplayName("con patrón y unidad vigentes se guarda y se publica")
    void declaraYPublica() {
        ReferenceStandard guardado = servicio.declareUncertainties(declarar(unidad));

        assertThat(guardado.getIncertidumbres()).singleElement()
                .satisfies(u -> assertThat(u.idUnidad()).isEqualTo(unidad));
        verify(persistencia).save(patron);
        verify(eventos).dispatchAll(any());
    }

    @Test
    @DisplayName("un patrón que no existe es 404 del patrón")
    void patronInexistente() {
        UUID otro = UUID.randomUUID();
        when(persistencia.findById(otro)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.declareUncertainties(new DeclareStandardUncertaintiesCommand(otro, List.of())))
                .isInstanceOf(ReferenceStandardNotFoundException.class);
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("un patrón retirado se rechaza antes de mirar las unidades, y no se guarda nada")
    void patronRetirado() {
        ReferenceStandard retirado = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "SN-2", "CAL-2",
                LocalDate.of(2027, 3, 31), ReferenceStandardSheet.VACIA, false, List.of());
        when(persistencia.findById(retirado.getId())).thenReturn(Optional.of(retirado));

        assertThatThrownBy(() -> servicio.declareUncertainties(new DeclareStandardUncertaintiesCommand(
                        retirado.getId(), List.of(new StandardUncertainty(
                                UUID.randomUUID(), new BigDecimal("0.1"), new BigDecimal("2"))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        verify(persistencia, never()).save(any());
        verify(metrologia, never()).findUnitById(any());
    }

    @Test
    @DisplayName("más incertidumbres que el tope se rechazan antes de consultar una sola unidad")
    void topeDeIncertidumbres() {
        List<StandardUncertainty> cincuentaYUna = java.util.stream.Stream.generate(
                        () -> new StandardUncertainty(UUID.randomUUID(), new BigDecimal("0.1"), new BigDecimal("2")))
                .limit(51).toList();

        assertThatThrownBy(() -> servicio.declareUncertainties(
                        new DeclareStandardUncertaintiesCommand(patron.getId(), cincuentaYUna)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("50 incertidumbres");
        verify(metrologia, never()).findUnitById(any());
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("una unidad que no existe es 404 de la unidad")
    void unidadInexistente() {
        UUID fantasma = UUID.randomUUID();
        when(metrologia.findUnitById(fantasma)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.declareUncertainties(declarar(fantasma)))
                .isInstanceOf(MeasurementUnitNotFoundException.class);
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("una unidad retirada no se estrena, pero la que el patrón ya declaraba puede seguir")
    void unidadRetirada() {
        UUID retirada = UUID.randomUUID();
        when(metrologia.findUnitById(retirada)).thenReturn(Optional.of(unidad(retirada, false)));

        assertThatThrownBy(() -> servicio.declareUncertainties(declarar(retirada)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirada");
        verify(persistencia, never()).save(any());

        patron.declareUncertainties(
                List.of(new StandardUncertainty(retirada, new BigDecimal("0.1"), new BigDecimal("2"))));
        patron.pullEvents();

        servicio.declareUncertainties(new DeclareStandardUncertaintiesCommand(patron.getId(), List.of(
                new StandardUncertainty(retirada, new BigDecimal("0.2"), new BigDecimal("2")))));

        verify(persistencia).save(patron);
    }

    @Test
    @DisplayName("declarar lo que ya había no guarda ni publica nada")
    void sinCambios() {
        patron.declareUncertainties(declarar(unidad).incertidumbres());
        patron.pullEvents();

        servicio.declareUncertainties(declarar(unidad));

        verify(persistencia, never()).save(any());
        verify(eventos, never()).dispatchAll(any());
    }

    @Test
    @DisplayName("la lista vacía no consulta ninguna unidad y quita lo declarado")
    void vaciar() {
        patron.declareUncertainties(declarar(unidad).incertidumbres());
        patron.pullEvents();

        servicio.declareUncertainties(new DeclareStandardUncertaintiesCommand(patron.getId(), List.of()));

        assertThat(patron.getIncertidumbres()).isEmpty();
        verify(persistencia).save(patron);
    }
}
