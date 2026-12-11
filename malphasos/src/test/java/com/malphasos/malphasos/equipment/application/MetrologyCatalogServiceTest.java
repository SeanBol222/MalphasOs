package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.services.metrology.MetrologyCatalogService;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** La consulta de una unidad por su identificador, que el reporte de calibración necesita para imprimir su símbolo. */
@ExtendWith(MockitoExtension.class)
class MetrologyCatalogServiceTest {

    @Mock private MetrologyCatalogPersistencePort metrologyCatalogPersistencePort;
    @InjectMocks private MetrologyCatalogService service;

    @Test
    @DisplayName("devuelve la unidad que existe")
    void existe() {
        UUID id = UUID.randomUUID();
        MeasurementUnit unidad = new MeasurementUnit(id, UUID.randomUUID(), "°C", "grado Celsius", true);
        when(metrologyCatalogPersistencePort.findUnitById(id)).thenReturn(Optional.of(unidad));

        assertThat(service.findUnitById(id)).isEqualTo(unidad);
    }

    @Test
    @DisplayName("una unidad que no existe se dice con su propio error")
    void noExiste() {
        UUID id = UUID.randomUUID();
        when(metrologyCatalogPersistencePort.findUnitById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findUnitById(id)).isInstanceOf(MeasurementUnitNotFoundException.class);
    }
}
