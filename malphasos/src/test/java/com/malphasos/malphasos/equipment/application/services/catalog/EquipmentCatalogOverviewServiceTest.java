package com.malphasos.malphasos.equipment.application.services.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentCatalogOverviewPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Cómo arma el servicio la página de tipos con lo que le dan sus dos puertos (2026-12-04). */
@ExtendWith(MockitoExtension.class)
class EquipmentCatalogOverviewServiceTest {

    @Mock private EquipmentCatalogOverviewPersistencePort consultas;
    @Mock private EquipmentTypePersistencePort tiposPort;
    @InjectMocks private EquipmentCatalogOverviewService servicio;

    private static final EquipmentTypeOverviewQuery CONSULTA = new EquipmentTypeOverviewQuery(null, false, 0, 15);

    private static EquipmentType tipo(UUID id, String nombre) {
        return EquipmentType.rehydrate(id, nombre, "Def", "Cuidado", "Digital", null, null, List.of(), true);
    }

    @Test
    @DisplayName("respeta el orden de la consulta, no el del almacen, y pone a cada tipo lo suyo")
    void ordenYCuentas() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(consultas.findTypePage(CONSULTA)).thenReturn(new EquipmentTypeOverview.Page(List.of(a, b), 2));
        when(tiposPort.findAllById(List.of(a, b))).thenReturn(List.of(tipo(b, "Balanza"), tipo(a, "Autoclave")));
        when(consultas.typeStats(List.of(a, b)))
                .thenReturn(Map.of(a, new EquipmentTypeOverview.Stats(3, 2, "Limpieza")));

        EquipmentTypeOverview pagina = servicio.listTypes(CONSULTA);

        assertThat(pagina.filas()).extracting(fila -> fila.tipo().getId()).containsExactly(a, b);
        assertThat(pagina.filas().get(0).modelos()).isEqualTo(3);
        assertThat(pagina.filas().get(0).primerPaso()).isEqualTo("Limpieza");
        // Sin cuentas: ceros, no un hueco.
        assertThat(pagina.filas().get(1).modelos()).isZero();
        assertThat(pagina.filas().get(1).primerPaso()).isNull();
    }

    @Test
    @DisplayName("un tipo que desaparece entre las dos consultas se salta, en vez de romper la pagina")
    void unTipoQueYaNoEsta() {
        UUID a = UUID.randomUUID();
        UUID borrado = UUID.randomUUID();
        when(consultas.findTypePage(CONSULTA)).thenReturn(new EquipmentTypeOverview.Page(List.of(borrado, a), 2));
        when(tiposPort.findAllById(List.of(borrado, a))).thenReturn(List.of(tipo(a, "Autoclave")));
        when(consultas.typeStats(any())).thenReturn(Map.of());

        assertThat(servicio.listTypes(CONSULTA).filas()).extracting(fila -> fila.tipo().getId()).containsExactly(a);
    }

    @Test
    @DisplayName("una pagina vacia no pregunta que contar")
    void vacia() {
        when(consultas.findTypePage(CONSULTA)).thenReturn(new EquipmentTypeOverview.Page(List.of(), 0));
        when(tiposPort.findAllById(List.of())).thenReturn(List.of());

        assertThat(servicio.listTypes(CONSULTA).filas()).isEmpty();
        verify(consultas, never()).typeStats(any());
    }

    @Test
    @DisplayName("la pagina pedida se acota: entre 1 y 100 filas, y nunca antes de la primera")
    void paginaAcotada() {
        EquipmentTypeOverviewQuery grande = new EquipmentTypeOverviewQuery(null, false, -3, 500);
        EquipmentTypeOverviewQuery vacia = new EquipmentTypeOverviewQuery(null, false, 0, 0);

        assertThat(grande.tamano()).isEqualTo(EquipmentTypeOverviewQuery.TAMANO_MAXIMO).isEqualTo(100);
        assertThat(grande.pagina()).isZero();
        assertThat(vacia.tamano()).isEqualTo(1);
    }
}
