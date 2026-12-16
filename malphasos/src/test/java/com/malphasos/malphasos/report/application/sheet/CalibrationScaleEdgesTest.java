package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationPlate;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bordes del informe de las balanzas (lote B) que las pruebas del lote no recorrían por su camino: un nombre de
 * posición nulo con el centro libre —la prueba que había lo ponía junto a «Centro», y la colisión lo rechazaba igual—
 * y una carga que trae más lecturas de las que pide la prueba, que en columnas no se esconden.
 */
class CalibrationScaleEdgesTest {

    private static Prueba repetibilidad(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();
        CalibrationSheet hoja = CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());

        return hoja.parametros().get(0).pruebas().stream().filter(Prueba::repetibilidad).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("un nombre nulo deja el plato sin dibujo también con el centro libre: no se toma por «centro»")
    void nombreNuloConElCentroLibre() {
        List<String> soloNulo = new ArrayList<>();
        soloNulo.add(null);
        List<String> conEsquina = new ArrayList<>(List.of("Adelante, izquierda"));
        conEsquina.add(null);
        List<String> entreEsquinas = Arrays.asList("Adelante, izquierda", null, "Atrás, derecha");

        assertThat(CalibrationPlate.of(soloNulo)).isEmpty();
        assertThat(CalibrationPlate.of(conEsquina)).isEmpty();
        assertThat(CalibrationPlate.of(entreEsquinas)).isEmpty();
        // Sin el nulo, las mismas esquinas sí se dibujan: lo que vacía el plato es el nulo.
        assertThat(CalibrationPlate.of(List.of("Adelante, izquierda", "Atrás, derecha"))).isPresent();
    }

    @Test
    @DisplayName("una carga con más lecturas de las que pide la prueba: en columnas salen todas, con rayas en las demás")
    void masLecturasQueRepeticiones() {
        UnaCalibracion base = UnaCalibracion.bascula().borrador();
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 0),
                "40.0", "40.0", "40.0", "40.0", "40.0", "40.0", "40.0", "40.0", "40.0", "40.0", "40.1", "40.2");

        Prueba prueba = repetibilidad(base);

        assertThat(prueba.columnas()).isNotNull();
        assertThat(prueba.columnas().lecturas()).hasSize(12);
        assertThat(prueba.columnas().lecturas().get(10).valores()).containsExactly("40,1", "—", "—");
        assertThat(prueba.columnas().lecturas().get(11).valores()).containsExactly("40,2", "—", "—");
        assertThat(prueba.columnas().lecturas().get(9).valores()).containsExactly("40,0", "80,0", "120,0");
    }
}
