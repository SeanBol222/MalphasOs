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
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Plantillas de calibración de prueba, armadas como llegan de la base: con {@code rehydrate}, que no valida.
 *
 * <p>Desde V75 cada calibración es de una familia, y la familia limita los parámetros —una balanza tiene uno solo,
 * «Masa»—, las pruebas —las posiciones solo en balanzas— y, desde el 2026-12-15, las lecturas y los puntos de la
 * repetibilidad. Estas plantillas son anteriores y prueban el cálculo y el reporte, que no dependen de la familia:
 * se arman sin pasar por {@code create}, para que ningún límite de una familia —los de hoy ni los que vengan— las
 * rompa. Lo que el agregado haría al declarar se hace aquí: identificadores nuevos, el orden de los puntos y la
 * escala de seis decimales. El tipo {@link #TIPO} queda asociado.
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
     * Una calibración vigente de termometría con esos parámetros, en ese orden, asociada a {@link #TIPO}. Cada
     * parámetro, prueba y punto recibe un identificador nuevo; los puntos, su orden en la lista; los decimales, la
     * escala de seis de la columna; y una prueba que no dice sus lecturas lee una vez. No se le aplican las reglas
     * de la familia (ver la nota de la clase); {@code rehydrate} ordena las pruebas como se imprimen.
     */
    public static CalibrationTemplate armar(String metodo, ParameterDraft... parametros) {
        List<CalibrationParameter> armados = new ArrayList<>();
        for (ParameterDraft parametro : parametros) {
            List<CalibrationTest> pruebas = new ArrayList<>();
            for (TestDraft prueba : parametro.pruebas()) {
                List<CalibrationPoint> puntos = new ArrayList<>();
                for (PointDraft punto : prueba.puntos()) {
                    puntos.add(new CalibrationPoint(UUID.randomUUID(), puntos.size() + 1, escala(punto.valor()),
                            punto.posicion() == null ? null : punto.posicion().trim(), escala(punto.emp()),
                            punto.empInterpolado()));
                }
                pruebas.add(new CalibrationTest(UUID.randomUUID(), prueba.forma(),
                        prueba.repeticiones() == null ? 1 : prueba.repeticiones(), escala(prueba.carga()), puntos));
            }
            armados.add(new CalibrationParameter(parametro.id() != null ? parametro.id() : UUID.randomUUID(),
                    parametro.nombre().trim(), parametro.idUnidad(), armados.size() + 1,
                    parametro.resolucionEnCero(), pruebas));
        }

        return CalibrationTemplate.rehydrate(UUID.randomUUID(), "Plantilla de prueba", CalibrationFamily.TERMOMETRIA,
                true, metodo, armados, List.of(TIPO));
    }

    /** La escala de numeric(14, 6), la que el agregado le da a un decimal al declarar. */
    private static BigDecimal escala(BigDecimal valor) {
        return valor == null ? null : valor.setScale(6, RoundingMode.UNNECESSARY);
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
