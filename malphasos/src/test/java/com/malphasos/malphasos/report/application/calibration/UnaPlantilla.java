package com.malphasos.malphasos.report.application.calibration;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Plantillas de calibración de prueba, declaradas como lo haría el catálogo: por el propio agregado, para que
 * los identificadores de parámetros, pruebas y puntos sean los que éste asigna.
 */
public final class UnaPlantilla {

    public static final UUID TIPO = UUID.randomUUID();
    public static final UUID UNIDAD = UUID.randomUUID();

    private UnaPlantilla() {
    }

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    /**
     * Un parámetro «Temperatura» con las tres pruebas: exactitud en 20 y 37 °C, posiciones con una carga de 100 en
     * «Centro» y «Borde», y repetibilidad de tres lecturas en 37 °C. Todos con un EMP de 0,5, salvo las posiciones.
     */
    public static CalibrationTemplate completa() {
        CalibrationTemplate plantilla = CalibrationTemplate.empty(TIPO);
        plantilla.declare("Comparacion directa contra el patron", List.of(parametro("Temperatura", false)));
        plantilla.pullEvents();

        return plantilla;
    }

    /** Lo mismo, con la resolución del cero contada dos veces, como una báscula. */
    public static CalibrationTemplate conResolucionEnCero() {
        CalibrationTemplate plantilla = CalibrationTemplate.empty(TIPO);
        plantilla.declare("Comparacion directa contra el patron", List.of(parametro("Masa", true)));
        plantilla.pullEvents();

        return plantilla;
    }

    /** Solo exactitud, en un punto: la más pequeña posible. */
    public static CalibrationTemplate soloExactitud() {
        CalibrationTemplate plantilla = CalibrationTemplate.empty(TIPO);
        plantilla.declare("Metodo", List.of(new ParameterDraft(null, "Presion", UNIDAD, false, List.of(
                new TestDraft(CalibrationShape.EXACTITUD, null, null,
                        List.of(new PointDraft(d("100"), null, d("1"), false)))))));
        plantilla.pullEvents();

        return plantilla;
    }

    /** Dos parámetros, para probar que no se mezclan. */
    public static CalibrationTemplate dosParametros() {
        CalibrationTemplate plantilla = CalibrationTemplate.empty(TIPO);
        plantilla.declare("Metodo", List.of(parametro("Temperatura", false), parametro("Humedad", false)));
        plantilla.pullEvents();

        return plantilla;
    }

    /**
     * Un termohigrómetro por comparación (V71): «Temperatura» con una exactitud de un punto libre X1 (EMP 1) y uno
     * con nominal de 37 (EMP 0,5), y una repetibilidad de tres lecturas en un punto libre R1 (EMP 1). Leída como la
     * guardaría la base, sin pasar por la declaración.
     */
    public static CalibrationTemplate conPuntosLibres() {
        return CalibrationTemplate.rehydrate(TIPO, "Comparacion directa contra el patron", List.of(
                new CalibrationParameter(UUID.randomUUID(), "Temperatura", UNIDAD, 1, false, List.of(
                        new CalibrationTest(UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(
                                new CalibrationPoint(UUID.randomUUID(), 1, null, null, d("1.000000"), false),
                                new CalibrationPoint(UUID.randomUUID(), 2, d("37.000000"), null, d("0.500000"), false))),
                        new CalibrationTest(UUID.randomUUID(), CalibrationShape.REPETIBILIDAD, 3, null, List.of(
                                new CalibrationPoint(UUID.randomUUID(), 1, null, null, d("1.000000"), false)))))));
    }

    /** Una plantilla sin parámetros: el tipo no se calibra. */
    public static CalibrationTemplate vacia() {
        return CalibrationTemplate.empty(TIPO);
    }

    private static ParameterDraft parametro(String nombre, boolean resolucionEnCero) {
        return new ParameterDraft(null, nombre, UNIDAD, resolucionEnCero, List.of(
                new TestDraft(CalibrationShape.EXACTITUD, null, null, List.of(
                        new PointDraft(d("20"), null, d("0.5"), false),
                        new PointDraft(d("37"), null, d("0.5"), false))),
                new TestDraft(CalibrationShape.POSICIONES, null, d("100"), List.of(
                        new PointDraft(null, "Centro", d("0.2"), false),
                        new PointDraft(null, "Borde", d("0.2"), false))),
                new TestDraft(CalibrationShape.REPETIBILIDAD, 3, null, List.of(
                        new PointDraft(d("37"), null, d("0.5"), false)))));
    }

    /** La prueba de una forma de un parámetro. */
    public static CalibrationTest prueba(CalibrationTemplate plantilla, int parametro, CalibrationShape forma) {
        return plantilla.getParametros().get(parametro).pruebas().stream()
                .filter(prueba -> prueba.forma() == forma)
                .findFirst()
                .orElseThrow();
    }

    /** El punto en la posición dada (desde 0) de la prueba de esa forma. */
    public static CalibrationPoint punto(CalibrationTemplate plantilla, int parametro, CalibrationShape forma, int posicion) {
        return prueba(plantilla, parametro, forma).puntos().get(posicion);
    }
}
