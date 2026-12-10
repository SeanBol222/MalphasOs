package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationParameterStandardsAssignedEvent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Los patrones de un parámetro de calibración (V70): un conjunto sin repetidos, que solo emite si cambia. */
class CalibrationParameterStandardsTest {

    private final UUID parametro = UUID.randomUUID();
    private final UUID pesas = UUID.randomUUID();
    private final UUID balanza = UUID.randomUUID();

    @Test
    @DisplayName("asignar fija el conjunto y emite un evento con el parámetro y los patrones")
    void asignar() {
        CalibrationParameterStandards patrones = CalibrationParameterStandards.empty(parametro);

        patrones.assign(List.of(pesas, balanza));

        assertThat(patrones.getPatrones()).containsExactlyInAnyOrder(pesas, balanza);
        assertThat(patrones.admite(pesas)).isTrue();
        assertThat(patrones.pullEvents()).singleElement()
                .isInstanceOfSatisfying(CalibrationParameterStandardsAssignedEvent.class, evento -> {
                    assertThat(evento.payload().idParametro()).isEqualTo(parametro);
                    assertThat(evento.payload().patrones()).containsExactly(pesas, balanza);
                });
    }

    @Test
    @DisplayName("lo mismo en otro orden no es un cambio y no emite")
    void loMismoNoEmite() {
        CalibrationParameterStandards patrones = CalibrationParameterStandards.rehydrate(parametro, List.of(pesas, balanza));

        patrones.assign(List.of(balanza, pesas));

        assertThat(patrones.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("la lista vacía los quita todos y lo anuncia")
    void vaciar() {
        CalibrationParameterStandards patrones = CalibrationParameterStandards.rehydrate(parametro, List.of(pesas));

        patrones.assign(List.of());

        assertThat(patrones.getPatrones()).isEmpty();
        assertThat(patrones.pullEvents()).hasSize(1);
    }

    @Test
    @DisplayName("un patrón repetido, uno sin identificador o la lista ausente se rechazan sin cambiar nada")
    void invalidos() {
        CalibrationParameterStandards patrones = CalibrationParameterStandards.rehydrate(parametro, List.of(pesas));

        assertThatThrownBy(() -> patrones.assign(List.of(balanza, balanza)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
        assertThatThrownBy(() -> patrones.assign(Arrays.asList(balanza, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("identificador");
        assertThatThrownBy(() -> patrones.assign(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no faltar");
        assertThat(patrones.getPatrones()).containsExactly(pesas);
        assertThat(patrones.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("100 patrones caben y 101 no")
    void tope() {
        CalibrationParameterStandards patrones = CalibrationParameterStandards.empty(parametro);
        List<UUID> cien = java.util.stream.Stream.generate(UUID::randomUUID).limit(100).toList();

        patrones.assign(cien);

        assertThat(patrones.getPatrones()).hasSize(100);
        List<UUID> cientoUno = new java.util.ArrayList<>(cien);
        cientoUno.add(UUID.randomUUID());
        assertThatThrownBy(() -> CalibrationParameterStandards.empty(parametro).assign(cientoUno))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100 patrones");
    }

    @Test
    @DisplayName("es de un parámetro, rehidratar no emite y lo que entrega no se puede alterar")
    void identidad() {
        assertThatThrownBy(() -> CalibrationParameterStandards.empty(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("parámetro");
        CalibrationParameterStandards patrones = CalibrationParameterStandards.rehydrate(parametro, List.of(pesas));

        assertThat(patrones.pullEvents()).isEmpty();
        assertThatThrownBy(() -> patrones.getPatrones().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
