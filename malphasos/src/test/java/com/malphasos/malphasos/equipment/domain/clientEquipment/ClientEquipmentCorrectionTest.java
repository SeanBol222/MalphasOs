package com.malphasos.malphasos.equipment.domain.clientEquipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Corregir el modelo y la serie de una unidad (2026-12-05): lo que decide el agregado. */
class ClientEquipmentCorrectionTest {

    private static final UUID ID = UUID.fromString("7a3e91aa-0000-0000-0000-000000000000");
    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID OTRO = UUID.randomUUID();

    private static ClientEquipment conSerie(String serie) {
        return ClientEquipment.rehydrate(ID, serie, MODELO, UUID.randomUUID(), null, null, null, null,
                "HV-CDN-0001", true);
    }

    @Test
    @DisplayName("cambia el modelo y la serie, recortada, y lo dice con un evento")
    void corrige() {
        ClientEquipment unidad = conSerie("MAL-1");

        unidad.correct(OTRO, "  SN-9  ");

        assertThat(unidad.getIdModelo()).isEqualTo(OTRO);
        assertThat(unidad.getSerie()).isEqualTo("SN-9");
        assertThat(unidad.pullEvents()).hasSize(1);
    }

    @Test
    @DisplayName("una serie vacía deja la provisional, o le pone una a la que tenía una real")
    void serieVacia() {
        ClientEquipment provisional = conSerie("P:7a3e91");
        provisional.correct(OTRO, "  ");
        assertThat(provisional.getSerie()).isEqualTo("P:7a3e91");

        ClientEquipment real = conSerie("INVENTADA");
        real.correct(MODELO, null);
        assertThat(real.getSerie()).isEqualTo("P:7a3e91");
    }

    @Test
    @DisplayName("corregir a lo mismo no emite nada")
    void aLoMismo() {
        ClientEquipment unidad = conSerie("SN-1");

        unidad.correct(MODELO, "SN-1");

        assertThat(unidad.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("sin modelo, o con una serie que empieza por «P:», se rechaza")
    void rechaza() {
        assertThatThrownBy(() -> conSerie("SN-1").correct(null, "SN-2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> conSerie("SN-1").correct(OTRO, "p:123"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
