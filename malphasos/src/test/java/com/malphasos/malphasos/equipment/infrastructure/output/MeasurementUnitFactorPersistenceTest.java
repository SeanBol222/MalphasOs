package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** El factor de conversión de cada unidad llega al dominio desde la base, tal como lo siembra V78. Solo lee. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MeasurementUnitFactorPersistenceTest {

    @Autowired private MetrologyCatalogPersistenceAdapter catalogo;

    @Test
    @DisplayName("mg llega con 0.001, kg con 1000 y °C sin factor")
    void elFactorLlega() {
        List<MeasurementUnit> unidades = catalogo.findAllActiveUnits();

        assertThat(unidades).filteredOn(u -> u.simbolo().equals("mg")).singleElement()
                .satisfies(u -> assertThat(u.factorConversion()).isEqualByComparingTo("0.001"));
        assertThat(unidades).filteredOn(u -> u.simbolo().equals("kg")).singleElement()
                .satisfies(u -> assertThat(u.factorConversion()).isEqualByComparingTo("1000"));
        assertThat(unidades).filteredOn(u -> u.simbolo().equals("°C")).singleElement()
                .satisfies(u -> assertThat(u.factorConversion()).isNull());
        assertThat(catalogo.findUnitById(unidades.stream().filter(u -> u.simbolo().equals("mg")).findFirst()
                .orElseThrow().id())).hasValueSatisfying(
                        u -> assertThat(u.factorConversion()).isEqualByComparingTo("0.001"));
    }
}
