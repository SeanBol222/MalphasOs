package com.malphasos.malphasos.report.application.calibration;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Plantillas de calibración de prueba, declaradas como lo haría el catálogo: por el propio agregado, para que
 * los identificadores de parámetros, pruebas y puntos sean los que éste asigna.
 *
 * <p>Desde V75 cada calibración es de una familia, y la familia limita los parámetros —una balanza tiene uno solo,
 * «Masa»— y las pruebas —las posiciones solo en balanzas—. Estas plantillas son anteriores y prueban el cálculo y
 * el reporte, que no dependen de la familia: cada parámetro se arma por el agregado en una calibración de balanzas
 * de un solo parámetro, donde caben las tres pruebas, y se juntan con {@code rehydrate}, que es como llegan de la
 * base y no vuelve a validar. El tipo {@link #TIPO} queda asociado.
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
        return armar("Comparacion directa contra el patron", parametro("Temperatura", false));
    }

    /** Lo mismo, con la resolución del cero contada dos veces, como una báscula. */
    public static CalibrationTemplate conResolucionEnCero() {
        return armar("Comparacion directa contra el patron", parametro("Masa", true));
    }

    /** Solo exactitud, en un punto: la más pequeña posible. */
    public static CalibrationTemplate soloExactitud() {
        return armar("Metodo", new ParameterDraft(null, "Presion", UNIDAD, false, List.of(
                new TestDraft(CalibrationShape.EXACTITUD, null, null,
                        List.of(new PointDraft(d("100"), null, d("1"), false))))));
    }

    /** Dos parámetros, para probar que no se mezclan. */
    public static CalibrationTemplate dosParametros() {
        return armar("Metodo", parametro("Temperatura", false), parametro("Humedad", false));
    }

    /**
     * Un termohigrómetro por comparación (V71): «Temperatura» con una exactitud de un punto libre X1 (EMP 1) y uno
     * con nominal de 37 (EMP 0,5), y una repetibilidad de tres lecturas en un punto libre R1 (EMP 1).
     */
    public static CalibrationTemplate conPuntosLibres() {
        return armar("Comparacion directa contra el patron", new ParameterDraft(null, "Temperatura",
                UNIDAD, false, List.of(
                        new TestDraft(CalibrationShape.EXACTITUD, null, null, List.of(
                                new PointDraft(null, null, d("1"), false),
                                new PointDraft(d("37"), null, d("0.5"), false))),
                        new TestDraft(CalibrationShape.REPETIBILIDAD, 3, null, List.of(
                                new PointDraft(null, null, d("1"), false))))));
    }

    /**
     * La misma calibración en otra familia, con todo lo demás igual: la familia solo decide el diseño del informe
     * (lote B), y {@code rehydrate} no vuelve a validar las reglas de la familia.
     */
    public static CalibrationTemplate enFamilia(CalibrationTemplate plantilla, CalibrationFamily familia) {
        return CalibrationTemplate.rehydrate(plantilla.getId(), plantilla.getNombre(), familia,
                plantilla.isEstadoActivo(), plantilla.getMetodo(), plantilla.getParametros(), plantilla.getTipos());
    }

    /** La «sin declarar»: el tipo no se calibra. */
    public static CalibrationTemplate vacia() {
        return CalibrationTemplate.undeclared();
    }

    /**
     * Una calibración vigente con esos parámetros, en ese orden, asociada a {@link #TIPO}: cada parámetro lo arma el
     * agregado —identificadores, orden de pruebas y puntos, escala de los decimales— y no se le aplican las reglas
     * de la familia (ver la nota de la clase).
     */
    public static CalibrationTemplate armar(String metodo, ParameterDraft... parametros) {
        List<CalibrationParameter> armados = new ArrayList<>();
        for (ParameterDraft parametro : parametros) {
            CalibrationParameter solo = CalibrationTemplate.create("Plantilla de prueba", CalibrationFamily.BALANZAS,
                    metodo, List.of(new ParameterDraft(parametro.id(), "Masa", parametro.idUnidad(),
                            parametro.resolucionEnCero(), parametro.pruebas()))).getParametros().getFirst();
            armados.add(new CalibrationParameter(solo.id(), parametro.nombre().trim(), solo.idUnidad(),
                    armados.size() + 1, solo.resolucionEnCero(), solo.pruebas()));
        }

        return CalibrationTemplate.rehydrate(UUID.randomUUID(), "Plantilla de prueba", CalibrationFamily.TERMOMETRIA,
                true, metodo, armados, List.of(TIPO));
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
