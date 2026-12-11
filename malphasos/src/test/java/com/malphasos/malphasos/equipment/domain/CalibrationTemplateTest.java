package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** La plantilla de calibración de un tipo (V70): sus reglas, su identidad y cuándo emite. */
class CalibrationTemplateTest {

    private static final String METODO = "Comparación directa contra patrones trazables";

    private final UUID tipo = UUID.randomUUID();
    private final UUID unidad = UUID.randomUUID();

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }

    private static PointDraft valor(String valor, String emp) {
        return new PointDraft(n(valor), null, n(emp), false);
    }

    /** Un punto libre (V71): sin valor nominal ni posición. */
    private static PointDraft libre(String emp) {
        return new PointDraft(null, null, n(emp), false);
    }

    private static PointDraft posicion(String nombre, String emp) {
        return new PointDraft(null, nombre, n(emp), false);
    }

    private static TestDraft exactitud(PointDraft... puntos) {
        return new TestDraft(CalibrationShape.EXACTITUD, null, null, List.of(puntos));
    }

    private static TestDraft repetibilidad(int veces, PointDraft... puntos) {
        return new TestDraft(CalibrationShape.REPETIBILIDAD, veces, null, List.of(puntos));
    }

    private static TestDraft posiciones(String carga, PointDraft... puntos) {
        return new TestDraft(CalibrationShape.POSICIONES, null, n(carga), List.of(puntos));
    }

    /** Sin pruebas dichas lleva una de exactitud: un parámetro sin ninguna no es válido. */
    private ParameterDraft parametro(String nombre, TestDraft... pruebas) {
        return new ParameterDraft(null, nombre, unidad, false, pruebasONinguna(pruebas));
    }

    private ParameterDraft conId(UUID id, String nombre, TestDraft... pruebas) {
        return new ParameterDraft(id, nombre, unidad, false, pruebasONinguna(pruebas));
    }

    private static List<TestDraft> pruebasONinguna(TestDraft[] pruebas) {
        return pruebas.length == 0 ? List.of(exactitud(valor("1", "1"))) : List.of(pruebas);
    }

    private CalibrationTemplate declarada(ParameterDraft... parametros) {
        CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);
        plantilla.declare(METODO, List.of(parametros));
        plantilla.pullEvents();

        return plantilla;
    }

    private static ParameterDraft comoEstaba(CalibrationParameter actual) {
        return new ParameterDraft(actual.id(), actual.nombre(), actual.idUnidad(), actual.resolucionEnCero(),
                actual.pruebas().stream()
                        .map(prueba -> new TestDraft(prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                prueba.puntos().stream()
                                        .map(punto -> new PointDraft(
                                                punto.valor(), punto.posicion(), punto.emp(), punto.empInterpolado()))
                                        .toList()))
                        .toList());
    }

    @Nested
    @DisplayName("declarar")
    class Declarar {

        @Test
        @DisplayName("fija método, parámetros, pruebas y puntos, les da identificador y orden, y emite un evento")
        void declarar() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare("  " + METODO + "  ", List.of(
                    parametro("Masa", exactitud(valor("100", "0.5"), valor("200", "0.6"))),
                    parametro("Volumen", repetibilidad(10, valor("1", "0.01")))));

            assertThat(plantilla.getMetodo()).isEqualTo(METODO);
            assertThat(plantilla.declarada()).isTrue();
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::nombre)
                    .containsExactly("Masa", "Volumen");
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
            CalibrationParameter masa = plantilla.getParametros().getFirst();
            assertThat(masa.id()).isNotNull();
            assertThat(masa.pruebas().getFirst().id()).isNotNull();
            assertThat(masa.pruebas().getFirst().puntos()).extracting(CalibrationPoint::orden).containsExactly(1, 2);
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeclaredEvent.class, evento -> {
                        assertThat(evento.payload().idTipoEquipo()).isEqualTo(tipo);
                        assertThat(evento.payload().parametros()).isEqualTo(2);
                    });
        }

        @Test
        @DisplayName("las pruebas de un parámetro quedan en el orden en que se imprimen, no en el que llegaron")
        void ordenDeLasFormas() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    repetibilidad(5, valor("100", "0.5")),
                    posiciones("50", posicion("Centro", "0.5"), posicion("Esquina", "0.5")),
                    exactitud(valor("100", "0.5"))));

            assertThat(plantilla.getParametros().getFirst().pruebas()).extracting(CalibrationTest::forma)
                    .containsExactly(CalibrationShape.EXACTITUD, CalibrationShape.POSICIONES,
                            CalibrationShape.REPETIBILIDAD);
        }

        @Test
        @DisplayName("el orden de un parámetro es su posición en la lista")
        void ordenDelParametro() {
            CalibrationTemplate plantilla = declarada(
                    parametro("Masa", exactitud(valor("1", "1"))), parametro("Volumen", exactitud(valor("1", "1"))));
            UUID masa = plantilla.getParametros().get(0).id();
            UUID volumen = plantilla.getParametros().get(1).id();

            plantilla.declare(METODO, List.of(
                    comoEstaba(plantilla.getParametros().get(1)), comoEstaba(plantilla.getParametros().get(0))));

            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::id).containsExactly(volumen, masa);
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("una lista vacía la retira: sin parámetros ni método, con un evento de cero parámetros")
        void retirar() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));

            plantilla.declare(null, List.of());

            assertThat(plantilla.declarada()).isFalse();
            assertThat(plantilla.getMetodo()).isNull();
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeclaredEvent.class,
                            evento -> assertThat(evento.payload().parametros()).isZero());
        }

        @Test
        @DisplayName("retirar la que no existe no emite nada")
        void retirarLaVacia() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, List.of());

            assertThat(plantilla.getMetodo()).isNull();
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("pedir lo que ya hay, con los mismos identificadores, no emite nada")
        void loMismoNoEmite() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1")),
                    posiciones("5", posicion("Centro", "1"), posicion("Borde", "1"))));
            List<CalibrationParameter> antes = plantilla.getParametros();

            plantilla.declare(METODO, antes.stream().map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("cambiar solo el método emite")
        void cambiarElMetodo() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));

            plantilla.declare("Otro método", plantilla.getParametros().stream()
                    .map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getMetodo()).isEqualTo("Otro método");
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("la lista no puede faltar")
        void listaNula() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no faltar");
        }

        @Test
        @DisplayName("con parámetros el método es obligatorio y no pasa de 2000 caracteres")
        void metodo() {
            ParameterDraft masa = parametro("Masa", exactitud(valor("1", "1")));

            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare("  ", List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("método");
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(null, List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("método");
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare("x".repeat(2001), List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2000");
            CalibrationTemplate justo = CalibrationTemplate.empty(tipo);
            justo.declare("x".repeat(2000), List.of(masa));
            assertThat(justo.getMetodo()).hasSize(2000);
        }

        @Test
        @DisplayName("un parámetro sin pruebas no es válido, ni con la lista vacía ni sin ella")
        void parametroSinPruebas() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            assertThatThrownBy(() -> plantilla.declare(METODO,
                            List.of(new ParameterDraft(null, "Masa", unidad, false, List.of()))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos una prueba");
            assertThatThrownBy(() -> plantilla.declare(METODO,
                            List.of(new ParameterDraft(null, "Masa", unidad, false, null))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos una prueba");
            assertThat(plantilla.declarada()).isFalse();
            assertThat(plantilla.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("parámetros")
    class Parametros {

        @Test
        @DisplayName("el nombre es obligatorio, no pasa de 80 caracteres y no se repite sin mirar mayúsculas")
        void nombre() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(parametro("  "))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(parametro("x".repeat(81)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("80");
            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(parametro("Masa"), parametro(" MASA "))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Dos parámetros");
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("la unidad es obligatoria")
        void unidad() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO,
                            List.of(new ParameterDraft(null, "Masa", null, false, List.of()))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unidad");
        }

        @Test
        @DisplayName("la resolución en cero se guarda tal cual")
        void resolucionEnCero() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, List.of(new ParameterDraft(null, "Masa", unidad, true, List.of(exactitud(valor("1", "1"))))));

            assertThat(plantilla.getParametros().getFirst().resolucionEnCero()).isTrue();
        }

        @Test
        @DisplayName("un identificador que no es de la plantilla es un parámetro que no existe")
        void identificadorAjeno() {
            UUID ajeno = UUID.randomUUID();
            CalibrationTemplate plantilla = declarada(parametro("Masa"));

            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(conId(ajeno, "Masa"))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class)
                    .hasMessageContaining(ajeno.toString());
        }

        @Test
        @DisplayName("un parámetro retirado antes ya no es de la plantilla")
        void identificadorRetirado() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"), parametro("Volumen"));
            UUID volumen = plantilla.getParametros().get(1).id();
            plantilla.declare(METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));

            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(conId(volumen, "Volumen"))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class);
        }

        @Test
        @DisplayName("el mismo identificador dos veces es un error de quien arma la lista")
        void identificadorRepetido() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"));
            UUID masa = plantilla.getParametros().getFirst().id();

            assertThatThrownBy(() -> plantilla.declare(METODO, List.of(conId(masa, "Masa"), conId(masa, "Otra"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
        }

        @Test
        @DisplayName("renombrar un parámetro con su identificador lo conserva; sin él, nace otro")
        void renombrar() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"));
            UUID masa = plantilla.getParametros().getFirst().id();

            plantilla.declare(METODO, List.of(conId(masa, "Masa en balanza")));

            assertThat(plantilla.getParametros().getFirst().id()).isEqualTo(masa);
            assertThat(plantilla.getParametros().getFirst().nombre()).isEqualTo("Masa en balanza");

            plantilla.declare(METODO, List.of(parametro("Masa en balanza")));

            assertThat(plantilla.getParametros().getFirst().id()).isNotEqualTo(masa);
        }

        @Test
        @DisplayName("dos parámetros pueden compartir la unidad: la frecuencia por ECG y por SpO2 van en lpm")
        void mismaUnidad() {
            CalibrationTemplate plantilla = declarada(parametro("FC por ECG"), parametro("FC por SpO2"));

            assertThat(plantilla.getParametros()).hasSize(2);
        }
    }

    @Nested
    @DisplayName("pruebas")
    class Pruebas {

        private void rechaza(TestDraft prueba, String mensaje) {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa", prueba))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(mensaje);
        }

        @Test
        @DisplayName("una forma no se repite en un parámetro")
        void formaRepetida() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa",
                            exactitud(valor("1", "1")), exactitud(valor("2", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos pruebas");
        }

        @Test
        @DisplayName("la forma es obligatoria")
        void formaNula() {
            rechaza(new TestDraft(null, 1, null, List.of(valor("1", "1"))), "forma");
        }

        @Test
        @DisplayName("exactitud lee una vez: sin decirlo vale una, y dos se rechaza")
        void exactitudUnaLectura() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().repeticiones()).isEqualTo(1);
            rechaza(new TestDraft(CalibrationShape.EXACTITUD, 2, null, List.of(valor("1", "1"))), "una sola vez");
        }

        @Test
        @DisplayName("exactitud y repetibilidad no llevan carga")
        void sinCarga() {
            rechaza(new TestDraft(CalibrationShape.EXACTITUD, null, n("5"), List.of(valor("1", "1"))), "carga");
            rechaza(new TestDraft(CalibrationShape.REPETIBILIDAD, 5, n("5"), List.of(valor("1", "1"))), "carga");
        }

        @Test
        @DisplayName("repetibilidad lee de 2 a 30 veces, y debe decirlo")
        void repetibilidadDeDosATreinta() {
            CalibrationTemplate minima = declarada(parametro("Masa", repetibilidad(2, valor("1", "1"))));
            CalibrationTemplate maxima = declarada(parametro("Masa", repetibilidad(30, valor("1", "1"))));

            assertThat(minima.getParametros().getFirst().pruebas().getFirst().repeticiones()).isEqualTo(2);
            assertThat(maxima.getParametros().getFirst().pruebas().getFirst().repeticiones()).isEqualTo(30);
            rechaza(repetibilidad(1, valor("1", "1")), "entre 2 y 30");
            rechaza(repetibilidad(31, valor("1", "1")), "entre 2 y 30");
            rechaza(new TestDraft(CalibrationShape.REPETIBILIDAD, null, null, List.of(valor("1", "1"))), "entre 2 y 30");
        }

        @Test
        @DisplayName("posiciones lleva una carga positiva y lee una vez")
        void posicionesCarga() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    posiciones("0.5", posicion("Centro", "1"), posicion("Borde", "1"))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().carga()).isEqualByComparingTo("0.5");
            rechaza(new TestDraft(CalibrationShape.POSICIONES, null, null,
                    List.of(posicion("Centro", "1"), posicion("Borde", "1"))), "carga mayor que cero");
            rechaza(posiciones("0", posicion("Centro", "1"), posicion("Borde", "1")), "carga mayor que cero");
            rechaza(posiciones("-1", posicion("Centro", "1"), posicion("Borde", "1")), "carga mayor que cero");
            rechaza(new TestDraft(CalibrationShape.POSICIONES, 3, n("1"),
                    List.of(posicion("Centro", "1"), posicion("Borde", "1"))), "una sola vez");
        }

        @Test
        @DisplayName("posiciones necesita al menos dos, distintas sin mirar mayúsculas")
        void posicionesMinimas() {
            rechaza(posiciones("1", posicion("Centro", "1")), "al menos 2 posiciones");
            rechaza(posiciones("1", posicion("Centro", "1"), posicion(" CENTRO", "1")), "dos veces");
        }

        @Test
        @DisplayName("una posición solo cabe en la prueba de posiciones, y esa solo admite posiciones")
        void posicionesYValores() {
            rechaza(exactitud(posicion("Centro", "1")), "solo cabe en la prueba de posiciones");
            rechaza(repetibilidad(3, posicion("Centro", "1")), "solo cabe en la prueba de posiciones");
            rechaza(posiciones("1", valor("1", "1"), valor("2", "1")), "son posiciones");
            rechaza(posiciones("1", new PointDraft(n("1"), "Centro", n("1"), false), posicion("Borde", "1")),
                    "son posiciones");
        }

        @Test
        @DisplayName("toda prueba necesita al menos un punto")
        void sinPuntos() {
            rechaza(new TestDraft(CalibrationShape.EXACTITUD, 1, null, List.of()), "al menos un punto");
            rechaza(new TestDraft(CalibrationShape.EXACTITUD, 1, null, null), "al menos un punto");
        }
    }

    @Nested
    @DisplayName("puntos")
    class Puntos {

        private void rechaza(PointDraft punto, String mensaje) {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo)
                            .declare(METODO, List.of(parametro("Masa", exactitud(punto)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(mensaje);
        }

        @Test
        @DisplayName("el error máximo permitido es obligatorio y mayor que cero")
        void emp() {
            rechaza(new PointDraft(n("1"), null, null, false), "mayor que cero");
            rechaza(valor("1", "0"), "mayor que cero");
            rechaza(valor("1", "-0.1"), "mayor que cero");
        }

        @Test
        @DisplayName("un punto sin valor ni posición es un punto libre, en exactitud y en repetibilidad, y conserva su EMP"
                + " (V71)")
        void puntoLibre() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura",
                    exactitud(libre("1"), libre("1")), repetibilidad(10, libre("0.5"))));

            List<CalibrationPoint> exactitud = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();
            assertThat(exactitud).extracting(CalibrationPoint::valor).containsOnlyNulls();
            assertThat(exactitud).extracting(CalibrationPoint::posicion).containsOnlyNulls();
            assertThat(exactitud).extracting(CalibrationPoint::orden).containsExactly(1, 2);
            assertThat(exactitud.getFirst().emp()).isEqualByComparingTo("1");
            assertThat(plantilla.getParametros().getFirst().pruebas().get(1).puntos().getFirst().valor()).isNull();
        }

        @Test
        @DisplayName("una prueba puede mezclar puntos libres y con valor nominal (V71)")
        void libresYConValor() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura",
                    exactitud(libre("1"), valor("37", "0.5"))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos())
                    .extracting(CalibrationPoint::valor)
                    .containsExactly(null, n("37.000000"));
        }

        @Test
        @DisplayName("un punto libre no cabe en la prueba de posiciones: allí todo punto es una posición con nombre")
        void libreNoEsPosicion() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa",
                            posiciones("1", libre("1"), posicion("Borde", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("son posiciones");
        }

        @Test
        @DisplayName("un punto libre también necesita su error máximo permitido, mayor que cero")
        void libreConEmp() {
            rechaza(new PointDraft(null, null, null, false), "mayor que cero");
            rechaza(libre("0"), "mayor que cero");
        }

        @Test
        @DisplayName("el nombre de una posición no está en blanco ni pasa de 60 caracteres")
        void nombreDePosicion() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO,
                            List.of(parametro("Masa", posiciones("1", posicion("  ", "1"), posicion("B", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("en blanco");
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa",
                            posiciones("1", posicion("x".repeat(61), "1"), posicion("B", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("60");
        }

        @Test
        @DisplayName("los decimales caben en numeric(14, 6): seis decimales y ocho enteros")
        void decimales() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    exactitud(valor("0.000001", "0.000002"), valor("99999999.999999", "1"))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().valor())
                    .isEqualByComparingTo("0.000001");
            rechaza(valor("0.0000001", "1"), "6 decimales");
            rechaza(valor("1", "0.0000001"), "6 decimales");
            rechaza(valor("100000000", "1"), "8 cifras enteras");
        }

        @Test
        @DisplayName("un valor puede repetirse y ser negativo: una subida y bajada repite valores, y hay temperaturas bajo cero")
        void sinUnicoPorValor() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura",
                    exactitud(valor("-20", "0.5"), valor("50", "0.5"), valor("50", "0.5"))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).hasSize(3);
        }

        @Test
        @DisplayName("un valor con otra escala es el mismo valor: 50 y 50.000000 no son un cambio")
        void escala() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("50", "0.5"))));

            plantilla.declare(METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Masa",
                    exactitud(valor("50.000000", "0.50")))));

            assertThat(plantilla.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("qué conserva al volver a declarar")
    class Identidad {

        private CalibrationPoint primerPunto(CalibrationTemplate plantilla) {
            return plantilla.getParametros().getFirst().pruebas().getFirst().puntos().getFirst();
        }

        @Test
        @DisplayName("una prueba de la misma forma, con las mismas lecturas, conserva su identificador aunque cambien sus puntos")
        void pruebaConservada() {
            CalibrationTemplate plantilla = declarada(parametro("Volumen", repetibilidad(5, valor("1", "1"))));
            UUID prueba = plantilla.getParametros().getFirst().pruebas().getFirst().id();

            plantilla.declare(METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Volumen",
                    repetibilidad(5, valor("1", "1"), valor("2", "1")))));

            CalibrationTest despues = plantilla.getParametros().getFirst().pruebas().getFirst();
            assertThat(despues.id()).isEqualTo(prueba);
            assertThat(despues.puntos()).hasSize(2);
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("con otras lecturas por punto la prueba y sus puntos nacen de nuevo, y las demás pruebas se conservan")
        void otrasRepeticiones() {
            CalibrationTemplate plantilla = declarada(parametro("Volumen",
                    exactitud(valor("1", "1")), repetibilidad(5, valor("1", "1"), valor("2", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();
            CalibrationTest exactitudAntes = antes.pruebas().get(0);
            CalibrationTest repetibilidadAntes = antes.pruebas().get(1);

            plantilla.declare(METODO, List.of(conId(antes.id(), "Volumen",
                    exactitud(valor("1", "1")), repetibilidad(10, valor("1", "1"), valor("2", "1")))));

            List<CalibrationTest> despues = plantilla.getParametros().getFirst().pruebas();
            assertThat(despues.get(0)).isEqualTo(exactitudAntes);
            assertThat(despues.get(1).repeticiones()).isEqualTo(10);
            assertThat(despues.get(1).id()).isNotEqualTo(repetibilidadAntes.id());
            assertThat(despues.get(1).puntos()).extracting(CalibrationPoint::id)
                    .doesNotContainAnyElementsOf(repetibilidadAntes.puntos().stream().map(CalibrationPoint::id).toList());
        }

        @Test
        @DisplayName("una prueba de una forma nueva nace con otro identificador, y la que falta desaparece")
        void pruebaNuevaYQuitada() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID exactitud = plantilla.getParametros().getFirst().pruebas().getFirst().id();

            plantilla.declare(METODO, List.of(conId(id, "Masa", repetibilidad(3, valor("1", "1")))));

            List<CalibrationTest> pruebas = plantilla.getParametros().getFirst().pruebas();
            assertThat(pruebas).singleElement().satisfies(prueba -> {
                assertThat(prueba.forma()).isEqualTo(CalibrationShape.REPETIBILIDAD);
                assertThat(prueba.id()).isNotEqualTo(exactitud);
            });
        }

        @Test
        @DisplayName("la prueba de un parámetro nuevo no hereda la de otro que tenía la misma forma")
        void pruebaDeOtroParametro() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));
            UUID exactitudDeMasa = plantilla.getParametros().getFirst().pruebas().getFirst().id();

            plantilla.declare(METODO, List.of(
                    comoEstaba(plantilla.getParametros().getFirst()), parametro("Volumen", exactitud(valor("1", "1")))));

            assertThat(plantilla.getParametros().get(1).pruebas().getFirst().id()).isNotEqualTo(exactitudDeMasa);
        }

        @Test
        @DisplayName("un punto idéntico conserva su identificador aunque cambie su orden")
        void puntoIdentico() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("100", "0.5"))));
            CalibrationPoint antes = primerPunto(plantilla);

            plantilla.declare(METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Masa",
                    exactitud(valor("50", "0.4"), valor("100", "0.5")))));

            List<CalibrationPoint> puntos = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();
            assertThat(puntos.get(1).id()).isEqualTo(antes.id());
            assertThat(puntos.get(1).orden()).isEqualTo(2);
            assertThat(puntos.get(0).id()).isNotEqualTo(antes.id());
        }

        @Test
        @DisplayName("un punto cambiado nace con otro identificador, sea en su valor, su error o su marca")
        void puntoCambiado() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("100", "0.5"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID punto = primerPunto(plantilla).id();

            plantilla.declare(METODO, List.of(conId(id, "Masa", exactitud(valor("100", "0.6")))));
            UUID porError = primerPunto(plantilla).id();
            plantilla.declare(METODO, List.of(conId(id, "Masa", exactitud(valor("101", "0.6")))));
            UUID porValor = primerPunto(plantilla).id();
            plantilla.declare(METODO, List.of(conId(id, "Masa",
                    exactitud(new PointDraft(n("101"), null, n("0.6"), true)))));
            UUID porMarca = primerPunto(plantilla).id();

            assertThat(List.of(punto, porError, porValor, porMarca)).doesNotHaveDuplicates();
            assertThat(primerPunto(plantilla).empInterpolado()).isTrue();
        }

        @Test
        @DisplayName("con dos puntos idénticos, cada uno conserva el suyo y no se reparte uno entre los dos")
        void puntosRepetidos() {
            CalibrationTemplate plantilla = declarada(
                    parametro("Masa", exactitud(valor("50", "0.5"), valor("50", "0.5"))));
            List<CalibrationPoint> antes = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();

            plantilla.declare(METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).isEqualTo(antes);
            assertThat(antes.get(0).id()).isNotEqualTo(antes.get(1).id());
        }

        @Test
        @DisplayName("dos puntos libres con el mismo EMP son intercambiables: al volver a declarar conservan los suyos en"
                + " orden, y uno que cambia de EMP nace de nuevo (V71)")
        void puntosLibresIntercambiables() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(libre("1"), libre("1"))));
            UUID id = plantilla.getParametros().getFirst().id();
            List<CalibrationPoint> antes = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();

            plantilla.declare(METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));
            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).isEqualTo(antes);

            plantilla.declare(METODO, List.of(conId(id, "Temperatura", exactitud(libre("1"), libre("2")))));
            List<CalibrationPoint> despues = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();
            assertThat(despues.get(0).id()).isEqualTo(antes.get(0).id());
            assertThat(despues.get(1).id()).isNotIn(antes.get(0).id(), antes.get(1).id());
        }

        @Test
        @DisplayName("volver a declarar los mismos puntos libres conserva sus identificadores y no emite nada (V71)")
        void puntosLibresIgualesNoEmiten() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura",
                    exactitud(libre("1"), libre("1"), valor("37", "0.5")), repetibilidad(10, libre("0.5"))));
            List<CalibrationParameter> antes = plantilla.getParametros();

            plantilla.declare(METODO, antes.stream().map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("un punto libre no hereda el identificador de uno con nominal del mismo EMP, ni al revés (V71)")
        void libreYNominalNoSeConfunden() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(valor("20", "1"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID conNominal = primerPunto(plantilla).id();

            plantilla.declare(METODO, List.of(conId(id, "Temperatura", exactitud(libre("1"), valor("20", "1")))));

            List<CalibrationPoint> despues = plantilla.getParametros().getFirst().pruebas().getFirst().puntos();
            assertThat(despues.get(0).id()).isNotEqualTo(conNominal);
            assertThat(despues.get(1).id()).isEqualTo(conNominal);
        }

        @Test
        @DisplayName("ponerle o quitarle el nominal a un punto lo retira y nace otro (V71)")
        void libreANominal() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(libre("1"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID libreAntes = primerPunto(plantilla).id();

            plantilla.declare(METODO, List.of(conId(id, "Temperatura", exactitud(valor("20", "1")))));
            UUID conNominal = primerPunto(plantilla).id();
            plantilla.declare(METODO, List.of(conId(id, "Temperatura", exactitud(libre("1")))));

            assertThat(List.of(libreAntes, conNominal, primerPunto(plantilla).id())).doesNotHaveDuplicates();
        }

        @Test
        @DisplayName("los puntos de otra prueba no se heredan aunque sean idénticos")
        void puntoDeOtraPrueba() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("50", "0.5"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID punto = primerPunto(plantilla).id();

            plantilla.declare(METODO, List.of(conId(id, "Masa", repetibilidad(3, valor("50", "0.5")))));

            assertThat(primerPunto(plantilla).id()).isNotEqualTo(punto);
        }
    }

    @Nested
    @DisplayName("topes de tamaño")
    class Topes {

        @Test
        @DisplayName("50 parámetros caben y 51 no")
        void parametros() {
            List<ParameterDraft> cincuenta = java.util.stream.IntStream.rangeClosed(1, 50)
                    .mapToObj(i -> parametro("P" + i, exactitud(valor("1", "1")))).toList();
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, cincuenta);

            assertThat(plantilla.getParametros()).hasSize(50);
            List<ParameterDraft> cincuentaYUno = new java.util.ArrayList<>(cincuenta);
            cincuentaYUno.add(parametro("P51", exactitud(valor("1", "1"))));
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, cincuentaYUno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("50 parámetros");
        }

        private ParameterDraft conPuntos(int cuantos) {
            PointDraft[] puntos = java.util.stream.IntStream.rangeClosed(1, cuantos)
                    .mapToObj(i -> valor(String.valueOf(i), "1")).toArray(PointDraft[]::new);

            return parametro("Masa", exactitud(puntos));
        }

        @Test
        @DisplayName("200 puntos por prueba caben y 201 no")
        void puntos() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, List.of(conPuntos(200)));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).hasSize(200);
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(conPuntos(201))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("200 puntos");
        }
    }

    @Nested
    @DisplayName("qué se conserva cuando cambia la unidad o la carga")
    class UnidadYCarga {

        private final UUID otraUnidad = UUID.randomUUID();

        private List<UUID> ids(CalibrationParameter parametro) {
            return parametro.pruebas().stream()
                    .flatMap(prueba -> java.util.stream.Stream.concat(
                            java.util.stream.Stream.of(prueba.id()), prueba.puntos().stream().map(CalibrationPoint::id)))
                    .toList();
        }

        @Test
        @DisplayName("con otra unidad el parámetro conserva el suyo pero ninguna de sus pruebas ni puntos")
        void otraUnidad() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    exactitud(valor("1", "1"), valor("2", "1")), repetibilidad(5, valor("1", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();

            plantilla.declare(METODO, List.of(new ParameterDraft(antes.id(), "Masa", otraUnidad, false,
                    comoEstaba(antes).pruebas())));

            CalibrationParameter despues = plantilla.getParametros().getFirst();
            assertThat(despues.id()).isEqualTo(antes.id());
            assertThat(despues.idUnidad()).isEqualTo(otraUnidad);
            assertThat(ids(despues)).hasSameSizeAs(ids(antes)).doesNotContainAnyElementsOf(ids(antes));
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("el evento dice qué parámetros cambiaron de unidad, y solo esos")
        void elEventoLoDice() {
            CalibrationTemplate plantilla = declarada(
                    parametro("Masa", exactitud(valor("1", "1"))), parametro("Volumen", exactitud(valor("1", "1"))));
            CalibrationParameter masa = plantilla.getParametros().get(0);
            CalibrationParameter volumen = plantilla.getParametros().get(1);

            plantilla.declare(METODO, List.of(
                    new ParameterDraft(masa.id(), "Masa", otraUnidad, false, comoEstaba(masa).pruebas()),
                    comoEstaba(volumen)));

            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeclaredEvent.class,
                            evento -> assertThat(evento.payload().parametrosConUnidadCambiada())
                                    .containsExactly(masa.id()));
        }

        @Test
        @DisplayName("un parámetro nuevo, o uno que solo cambia de nombre, no figura como de otra unidad")
        void sinCambioDeUnidad() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));
            CalibrationParameter masa = plantilla.getParametros().getFirst();

            plantilla.declare(METODO, List.of(
                    new ParameterDraft(masa.id(), "Masa en balanza", unidad, false, comoEstaba(masa).pruebas()),
                    parametro("Volumen", exactitud(valor("1", "1")))));

            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeclaredEvent.class,
                            evento -> assertThat(evento.payload().parametrosConUnidadCambiada()).isEmpty());
        }

        @Test
        @DisplayName("el cambio de unidad de un parámetro no toca las pruebas de los otros")
        void soloElParametroQueCambia() {
            CalibrationTemplate plantilla = declarada(
                    parametro("Masa", exactitud(valor("1", "1"))), parametro("Volumen", exactitud(valor("1", "1"))));
            CalibrationParameter masa = plantilla.getParametros().get(0);
            CalibrationParameter volumen = plantilla.getParametros().get(1);

            plantilla.declare(METODO, List.of(
                    new ParameterDraft(masa.id(), "Masa", otraUnidad, false, comoEstaba(masa).pruebas()),
                    comoEstaba(volumen)));

            assertThat(plantilla.getParametros().get(1)).isEqualTo(volumen);
        }

        @Test
        @DisplayName("con la misma unidad todo se conserva, aunque cambien el nombre y el orden")
        void mismaUnidad() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();

            plantilla.declare(METODO, List.of(new ParameterDraft(antes.id(), "Masa en balanza", unidad, true,
                    comoEstaba(antes).pruebas())));

            assertThat(ids(plantilla.getParametros().getFirst())).isEqualTo(ids(antes));
        }

        @Test
        @DisplayName("con otra carga la prueba de posiciones y sus puntos nacen de nuevo, y las demás pruebas se conservan")
        void otraCarga() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    exactitud(valor("1", "1")),
                    posiciones("50", posicion("Centro", "1"), posicion("Borde", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();
            CalibrationTest exactitudAntes = antes.pruebas().get(0);
            CalibrationTest posicionesAntes = antes.pruebas().get(1);

            plantilla.declare(METODO, List.of(conId(antes.id(), "Masa",
                    exactitud(valor("1", "1")), posiciones("60", posicion("Centro", "1"), posicion("Borde", "1")))));

            List<CalibrationTest> despues = plantilla.getParametros().getFirst().pruebas();
            assertThat(despues.get(0)).isEqualTo(exactitudAntes);
            assertThat(despues.get(1).id()).isNotEqualTo(posicionesAntes.id());
            assertThat(despues.get(1).puntos()).extracting(CalibrationPoint::id)
                    .doesNotContainAnyElementsOf(posicionesAntes.puntos().stream().map(CalibrationPoint::id).toList());
            assertThat(despues.get(1).carga()).isEqualByComparingTo("60");
        }

        @Test
        @DisplayName("con la misma carga, escrita con otra escala, la prueba de posiciones se conserva")
        void mismaCarga() {
            CalibrationTemplate plantilla = declarada(parametro("Masa",
                    posiciones("50", posicion("Centro", "1"), posicion("Borde", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();

            plantilla.declare(METODO, List.of(conId(antes.id(), "Masa",
                    posiciones("50.000000", posicion("Centro", "1"), posicion("Borde", "1")))));

            assertThat(plantilla.getParametros().getFirst()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("rehidratar")
    class Rehidratar {

        @Test
        @DisplayName("no emite y ordena cada nivel como se imprime")
        void rehidratar() {
            UUID parametro = UUID.randomUUID();
            CalibrationPoint segundo = new CalibrationPoint(UUID.randomUUID(), 2, n("2"), null, n("1"), false);
            CalibrationPoint primero = new CalibrationPoint(UUID.randomUUID(), 1, n("1"), null, n("1"), false);

            CalibrationTemplate plantilla = CalibrationTemplate.rehydrate(tipo, METODO, List.of(
                    new CalibrationParameter(UUID.randomUUID(), "B", unidad, 2, false, List.of()),
                    new CalibrationParameter(parametro, "A", unidad, 1, false, List.of(
                            new CalibrationTest(UUID.randomUUID(), CalibrationShape.REPETIBILIDAD, 3, null,
                                    List.of(segundo, primero)),
                            new CalibrationTest(UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null,
                                    List.of(primero))))));

            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::nombre).containsExactly("A", "B");
            assertThat(plantilla.getParametros().getFirst().pruebas()).extracting(CalibrationTest::forma)
                    .containsExactly(CalibrationShape.EXACTITUD, CalibrationShape.REPETIBILIDAD);
            assertThat(plantilla.getParametros().getFirst().pruebas().get(1).puntos())
                    .containsExactly(primero, segundo);
            assertThat(plantilla.parametroPorId(parametro)).isPresent();
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("sin parámetros no tiene método aunque la base lo traiga")
        void sinParametros() {
            assertThat(CalibrationTemplate.rehydrate(tipo, METODO, List.of()).getMetodo()).isNull();
        }

        @Test
        @DisplayName("es de un tipo")
        void deUnTipo() {
            assertThatThrownBy(() -> CalibrationTemplate.empty(null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tipo de equipo");
        }

        @Test
        @DisplayName("lo que entrega no se puede alterar")
        void copiaInmutable() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"));

            assertThatThrownBy(() -> plantilla.getParametros().clear())
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("los límites de longitud y de escala, por el lado que se acepta")
    class Limites {

        @Test
        @DisplayName("un nombre de 80 caracteres, y una posición de 60, caben; el método cuenta sin los espacios de los bordes")
        void justoEnElLimite() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(" " + "m".repeat(2000) + " ", List.of(parametro("n".repeat(80),
                    posiciones("1", posicion("p".repeat(60), "1"), posicion("Borde", "1")))));

            assertThat(plantilla.getMetodo()).hasSize(2000);
            assertThat(plantilla.getParametros().getFirst().nombre()).hasSize(80);
            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().posicion())
                    .hasSize(60);
        }

        @Test
        @DisplayName("la carga de las posiciones también cabe en numeric(14, 6): seis decimales y ocho enteros")
        void escalaDeLaCarga() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, List.of(parametro("Masa",
                    posiciones("99999999.999999", posicion("Centro", "1"), posicion("Borde", "1")))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().carga())
                    .isEqualByComparingTo("99999999.999999");
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa",
                            posiciones("0.0000001", posicion("Centro", "1"), posicion("Borde", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("6 decimales");
            assertThatThrownBy(() -> CalibrationTemplate.empty(tipo).declare(METODO, List.of(parametro("Masa",
                            posiciones("100000000", posicion("Centro", "1"), posicion("Borde", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("8 cifras enteras");
        }

        @Test
        @DisplayName("el valor negativo más grande y el error más pequeño que cabe en la columna se aceptan")
        void extremosNegativos() {
            CalibrationTemplate plantilla = CalibrationTemplate.empty(tipo);

            plantilla.declare(METODO, List.of(parametro("Temperatura",
                    exactitud(valor("-99999999.999999", "0.000001")))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().valor())
                    .isEqualByComparingTo("-99999999.999999");
        }
    }
}
