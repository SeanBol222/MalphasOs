package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateCreatedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeactivatedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateTypesAssignedEvent;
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
    private static final String NOMBRE = "Báscula de piso, 40 a 120 kg";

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

    /**
     * Crea una calibración con esos parámetros, en la familia en que caben las reglas de declarar que estas pruebas
     * ejercen: con alguna prueba de posiciones, de balanzas —su parámetro se llama «Masa»—; si no, de termometría,
     * donde caben varios parámetros con cualquier nombre. Las reglas de la familia tienen su propio bloque.
     */
    private CalibrationTemplate crear(String metodo, List<ParameterDraft> parametros) {
        return CalibrationTemplate.create(NOMBRE, familiaPara(parametros), metodo, parametros);
    }

    private static CalibrationFamily familiaPara(List<ParameterDraft> parametros) {
        boolean conPosiciones = parametros != null && parametros.stream()
                .filter(java.util.Objects::nonNull)
                .filter(parametro -> parametro.pruebas() != null)
                .flatMap(parametro -> parametro.pruebas().stream())
                .anyMatch(prueba -> prueba != null && prueba.forma() == CalibrationShape.POSICIONES);

        return conPosiciones ? CalibrationFamily.BALANZAS : CalibrationFamily.TERMOMETRIA;
    }

    private CalibrationTemplate declarada(ParameterDraft... parametros) {
        CalibrationTemplate plantilla = crear(METODO, List.of(parametros));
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
        @DisplayName("crear fija nombre, familia, método, parámetros, pruebas y puntos, les da identificador y orden, nace"
                + " vigente y sin tipos, y emite un evento")
        void crearUna() {
            CalibrationTemplate plantilla = CalibrationTemplate.create("  " + NOMBRE + "  ",
                    CalibrationFamily.TERMOMETRIA, "  " + METODO + "  ", List.of(
                    parametro("Temperatura", exactitud(valor("100", "0.5"), valor("200", "0.6"))),
                    parametro("Humedad", repetibilidad(10, valor("1", "0.01")))));

            assertThat(plantilla.getId()).isNotNull();
            assertThat(plantilla.getNombre()).isEqualTo(NOMBRE);
            assertThat(plantilla.getFamilia()).isEqualTo(CalibrationFamily.TERMOMETRIA);
            assertThat(plantilla.isEstadoActivo()).isTrue();
            assertThat(plantilla.getTipos()).isEmpty();
            assertThat(plantilla.getMetodo()).isEqualTo(METODO);
            assertThat(plantilla.declarada()).isTrue();
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::nombre)
                    .containsExactly("Temperatura", "Humedad");
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
            CalibrationParameter masa = plantilla.getParametros().getFirst();
            assertThat(masa.id()).isNotNull();
            assertThat(masa.pruebas().getFirst().id()).isNotNull();
            assertThat(masa.pruebas().getFirst().puntos()).extracting(CalibrationPoint::orden).containsExactly(1, 2);
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateCreatedEvent.class, evento -> {
                        assertThat(evento.payload().idPlantilla()).isEqualTo(plantilla.getId());
                        assertThat(evento.payload().familia()).isEqualTo(CalibrationFamily.TERMOMETRIA);
                        assertThat(evento.payload().parametros()).isEqualTo(2);
                        assertThat(evento.payload().idOriginal()).isNull();
                    });
        }

        @Test
        @DisplayName("declarar cambia nombre, método y parámetros, y emite un evento con su identidad")
        void declarar() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(valor("1", "1"))));

            plantilla.declare(" Termohigrómetro ", " Otro método ", List.of(
                    comoEstaba(plantilla.getParametros().getFirst()), parametro("Humedad", exactitud(valor("1", "1")))));

            assertThat(plantilla.getNombre()).isEqualTo("Termohigrómetro");
            assertThat(plantilla.getMetodo()).isEqualTo("Otro método");
            assertThat(plantilla.getParametros()).hasSize(2);
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeclaredEvent.class, evento -> {
                        assertThat(evento.payload().idPlantilla()).isEqualTo(plantilla.getId());
                        assertThat(evento.payload().parametros()).isEqualTo(2);
                    });
        }

        @Test
        @DisplayName("cambiar solo el nombre emite")
        void cambiarElNombre() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(valor("1", "1"))));

            plantilla.declare("Otro nombre", METODO, plantilla.getParametros().stream()
                    .map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getNombre()).isEqualTo("Otro nombre");
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("el nombre de la calibración es obligatorio y no pasa de 120 caracteres sin los espacios de los bordes")
        void nombreDeLaCalibracion() {
            List<ParameterDraft> uno = List.of(parametro("Temperatura"));

            assertThatThrownBy(() -> CalibrationTemplate.create("  ", CalibrationFamily.TERMOMETRIA, METODO, uno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
            assertThatThrownBy(() -> CalibrationTemplate.create(null, CalibrationFamily.TERMOMETRIA, METODO, uno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
            assertThatThrownBy(() -> CalibrationTemplate.create(
                            "x".repeat(121), CalibrationFamily.TERMOMETRIA, METODO, uno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("120");
            assertThat(CalibrationTemplate.create(" " + "x".repeat(120) + " ", CalibrationFamily.TERMOMETRIA, METODO,
                    uno).getNombre()).hasSize(120);
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            assertThatThrownBy(() -> plantilla.declare(" ", METODO, uno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
        }

        @Test
        @DisplayName("la familia es obligatoria")
        void familiaObligatoria() {
            assertThatThrownBy(() -> CalibrationTemplate.create(NOMBRE, null, METODO, List.of(parametro("Temperatura"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("familia");
        }

        @Test
        @DisplayName("una calibración nueva no conserva nada: un parámetro con identificador no existe en ella")
        void crearConIdentificador() {
            UUID ajeno = UUID.randomUUID();

            assertThatThrownBy(() -> crear(METODO, List.of(conId(ajeno, "Temperatura"))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class).hasMessageContaining(ajeno.toString());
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

            plantilla.declare(NOMBRE, METODO, List.of(
                    comoEstaba(plantilla.getParametros().get(1)), comoEstaba(plantilla.getParametros().get(0))));

            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::id).containsExactly(volumen, masa);
            assertThat(plantilla.getParametros()).extracting(CalibrationParameter::orden).containsExactly(1, 2);
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("una lista vacía ya no la retira (V75): es inválida, al crear y al declarar, y no cambia nada")
        void listaVacia() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(valor("1", "1"))));
            List<CalibrationParameter> antes = plantilla.getParametros();

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos un parámetro");
            assertThatThrownBy(() -> crear(METODO, List.of()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos un parámetro");
            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.declarada()).isTrue();
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("pedir lo que ya hay, con los mismos identificadores, no emite nada")
        void loMismoNoEmite() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1")),
                    posiciones("5", posicion("Centro", "1"), posicion("Borde", "1"))));
            List<CalibrationParameter> antes = plantilla.getParametros();

            plantilla.declare(NOMBRE, METODO, antes.stream().map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("cambiar solo el método emite")
        void cambiarElMetodo() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));

            plantilla.declare(NOMBRE, "Otro método", plantilla.getParametros().stream()
                    .map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getMetodo()).isEqualTo("Otro método");
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("la lista no puede faltar")
        void listaNula() {
            assertThatThrownBy(() -> crear(METODO, null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos un parámetro");
            assertThatThrownBy(() -> declarada(parametro("Temperatura")).declare(NOMBRE, METODO, null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos un parámetro");
        }

        @Test
        @DisplayName("un parámetro nulo en la lista es inválido, no un error interno")
        void parametroNulo() {
            java.util.List<ParameterDraft> conNulo = new java.util.ArrayList<>();
            conNulo.add(null);

            assertThatThrownBy(() -> declarada(parametro("Temperatura")).declare(NOMBRE, METODO, conNulo))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("necesita sus datos");
        }

        @Test
        @DisplayName("con parámetros el método es obligatorio y no pasa de 2000 caracteres")
        void metodo() {
            ParameterDraft masa = parametro("Masa", exactitud(valor("1", "1")));

            assertThatThrownBy(() -> crear("  ", List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("método");
            assertThatThrownBy(() -> crear(null, List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("método");
            assertThatThrownBy(() -> crear("x".repeat(2001), List.of(masa)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2000");
            CalibrationTemplate justo = crear("x".repeat(2000), List.of(masa));
            assertThat(justo.getMetodo()).hasSize(2000);
        }

        @Test
        @DisplayName("un parámetro sin pruebas no es válido, ni con la lista vacía ni sin ella")
        void parametroSinPruebas() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            List<CalibrationParameter> antes = plantilla.getParametros();

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO,
                            List.of(new ParameterDraft(null, "Masa", unidad, false, List.of()))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos una prueba");
            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO,
                            List.of(new ParameterDraft(null, "Masa", unidad, false, null))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("al menos una prueba");
            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("parámetros")
    class Parametros {

        @Test
        @DisplayName("el nombre es obligatorio, no pasa de 80 caracteres y no se repite sin mirar mayúsculas")
        void nombre() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(parametro("  "))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nombre");
            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(parametro("x".repeat(81)))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("80");
            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(parametro("Masa"), parametro(" MASA "))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Dos parámetros");
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("la unidad es obligatoria")
        void unidad() {
            assertThatThrownBy(() -> crear(METODO,
                            List.of(new ParameterDraft(null, "Masa", null, false, List.of()))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unidad");
        }

        @Test
        @DisplayName("la resolución en cero se guarda tal cual")
        void resolucionEnCero() {
            CalibrationTemplate plantilla = crear(METODO, List.of(new ParameterDraft(null, "Masa", unidad, true, List.of(exactitud(valor("1", "1"))))));

            assertThat(plantilla.getParametros().getFirst().resolucionEnCero()).isTrue();
        }

        @Test
        @DisplayName("un identificador que no es de la plantilla es un parámetro que no existe")
        void identificadorAjeno() {
            UUID ajeno = UUID.randomUUID();
            CalibrationTemplate plantilla = declarada(parametro("Masa"));

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(conId(ajeno, "Masa"))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class)
                    .hasMessageContaining(ajeno.toString());
        }

        @Test
        @DisplayName("un parámetro retirado antes ya no es de la plantilla")
        void identificadorRetirado() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"), parametro("Volumen"));
            UUID volumen = plantilla.getParametros().get(1).id();
            plantilla.declare(NOMBRE, METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(conId(volumen, "Volumen"))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class);
        }

        @Test
        @DisplayName("el mismo identificador dos veces es un error de quien arma la lista")
        void identificadorRepetido() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"));
            UUID masa = plantilla.getParametros().getFirst().id();

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(conId(masa, "Masa"), conId(masa, "Otra"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
        }

        @Test
        @DisplayName("renombrar un parámetro con su identificador lo conserva; sin él, nace otro")
        void renombrar() {
            CalibrationTemplate plantilla = declarada(parametro("Masa"));
            UUID masa = plantilla.getParametros().getFirst().id();

            plantilla.declare(NOMBRE, METODO, List.of(conId(masa, "Masa en balanza")));

            assertThat(plantilla.getParametros().getFirst().id()).isEqualTo(masa);
            assertThat(plantilla.getParametros().getFirst().nombre()).isEqualTo("Masa en balanza");

            plantilla.declare(NOMBRE, METODO, List.of(parametro("Masa en balanza")));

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
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa", prueba))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(mensaje);
        }

        @Test
        @DisplayName("una forma no se repite en un parámetro")
        void formaRepetida() {
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa",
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
        @DisplayName("repetibilidad debe decir cuántas veces lee, y fuera de 2 a 30 el mensaje es el general")
        void repetibilidadDeDosATreinta() {
            // Las dos familias leen de 5 a 10 veces desde el 2026-12-15 (sus bordes, en RepetibilidadDeLaFamilia):
            // 2 y 30 ya no caben al declarar, y fuera de ellos sigue el mensaje general, que mira antes que la familia.
            CalibrationTemplate minima = declarada(parametro("Masa", repetibilidad(5, valor("1", "1"))));
            CalibrationTemplate maxima = declarada(parametro("Masa", repetibilidad(10, valor("1", "1"))));

            assertThat(minima.getParametros().getFirst().pruebas().getFirst().repeticiones()).isEqualTo(5);
            assertThat(maxima.getParametros().getFirst().pruebas().getFirst().repeticiones()).isEqualTo(10);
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
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa", exactitud(punto)))))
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
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa",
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
            assertThatThrownBy(() -> crear(METODO,
                            List.of(parametro("Masa", posiciones("1", posicion("  ", "1"), posicion("B", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("en blanco");
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Masa",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Volumen",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(antes.id(), "Volumen",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Masa", repetibilidad(5, valor("1", "1")))));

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

            plantilla.declare(NOMBRE, METODO, List.of(
                    comoEstaba(plantilla.getParametros().getFirst()), parametro("Volumen", exactitud(valor("1", "1")))));

            assertThat(plantilla.getParametros().get(1).pruebas().getFirst().id()).isNotEqualTo(exactitudDeMasa);
        }

        @Test
        @DisplayName("un punto idéntico conserva su identificador aunque cambie su orden")
        void puntoIdentico() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("100", "0.5"))));
            CalibrationPoint antes = primerPunto(plantilla);

            plantilla.declare(NOMBRE, METODO, List.of(conId(plantilla.getParametros().getFirst().id(), "Masa",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Masa", exactitud(valor("100", "0.6")))));
            UUID porError = primerPunto(plantilla).id();
            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Masa", exactitud(valor("101", "0.6")))));
            UUID porValor = primerPunto(plantilla).id();
            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Masa",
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

            plantilla.declare(NOMBRE, METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));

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

            plantilla.declare(NOMBRE, METODO, List.of(comoEstaba(plantilla.getParametros().getFirst())));
            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).isEqualTo(antes);

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Temperatura", exactitud(libre("1"), libre("2")))));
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

            plantilla.declare(NOMBRE, METODO, antes.stream().map(CalibrationTemplateTest::comoEstaba).toList());

            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("un punto libre no hereda el identificador de uno con nominal del mismo EMP, ni al revés (V71)")
        void libreYNominalNoSeConfunden() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura", exactitud(valor("20", "1"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID conNominal = primerPunto(plantilla).id();

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Temperatura", exactitud(libre("1"), valor("20", "1")))));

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

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Temperatura", exactitud(valor("20", "1")))));
            UUID conNominal = primerPunto(plantilla).id();
            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Temperatura", exactitud(libre("1")))));

            assertThat(List.of(libreAntes, conNominal, primerPunto(plantilla).id())).doesNotHaveDuplicates();
        }

        @Test
        @DisplayName("los puntos de otra prueba no se heredan aunque sean idénticos")
        void puntoDeOtraPrueba() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("50", "0.5"))));
            UUID id = plantilla.getParametros().getFirst().id();
            UUID punto = primerPunto(plantilla).id();

            plantilla.declare(NOMBRE, METODO, List.of(conId(id, "Masa", repetibilidad(5, valor("50", "0.5")))));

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
            CalibrationTemplate plantilla = crear(METODO, cincuenta);

            assertThat(plantilla.getParametros()).hasSize(50);
            List<ParameterDraft> cincuentaYUno = new java.util.ArrayList<>(cincuenta);
            cincuentaYUno.add(parametro("P51", exactitud(valor("1", "1"))));
            assertThatThrownBy(() -> crear(METODO, cincuentaYUno))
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
            CalibrationTemplate plantilla = crear(METODO, List.of(conPuntos(200)));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos()).hasSize(200);
            assertThatThrownBy(() -> crear(METODO, List.of(conPuntos(201))))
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

            plantilla.declare(NOMBRE, METODO, List.of(new ParameterDraft(antes.id(), "Masa", otraUnidad, false,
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

            plantilla.declare(NOMBRE, METODO, List.of(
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

            plantilla.declare(NOMBRE, METODO, List.of(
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

            plantilla.declare(NOMBRE, METODO, List.of(
                    new ParameterDraft(masa.id(), "Masa", otraUnidad, false, comoEstaba(masa).pruebas()),
                    comoEstaba(volumen)));

            assertThat(plantilla.getParametros().get(1)).isEqualTo(volumen);
        }

        @Test
        @DisplayName("con la misma unidad todo se conserva, aunque cambien el nombre y el orden")
        void mismaUnidad() {
            CalibrationTemplate plantilla = declarada(parametro("Masa", exactitud(valor("1", "1"))));
            CalibrationParameter antes = plantilla.getParametros().getFirst();

            plantilla.declare(NOMBRE, METODO, List.of(new ParameterDraft(antes.id(), "Masa en balanza", unidad, true,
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(antes.id(), "Masa",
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

            plantilla.declare(NOMBRE, METODO, List.of(conId(antes.id(), "Masa",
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

            CalibrationTemplate plantilla = CalibrationTemplate.rehydrate(UUID.randomUUID(), NOMBRE,
                    CalibrationFamily.TERMOMETRIA, true, METODO, List.of(
                    new CalibrationParameter(UUID.randomUUID(), "B", unidad, 2, false, List.of()),
                    new CalibrationParameter(parametro, "A", unidad, 1, false, List.of(
                            new CalibrationTest(UUID.randomUUID(), CalibrationShape.REPETIBILIDAD, 3, null,
                                    List.of(segundo, primero)),
                            new CalibrationTest(UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null,
                                    List.of(primero))))), List.of(tipo));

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
            CalibrationTemplate retirada = CalibrationTemplate.rehydrate(
                    UUID.randomUUID(), NOMBRE, CalibrationFamily.BALANZAS, false, METODO, List.of(), List.of());

            assertThat(retirada.getMetodo()).isNull();
            assertThat(retirada.declarada()).isFalse();
        }

        @Test
        @DisplayName("una guardada tiene su identificador y su familia")
        void conIdentidad() {
            assertThatThrownBy(() -> CalibrationTemplate.rehydrate(
                            null, NOMBRE, CalibrationFamily.BALANZAS, true, METODO, List.of(), List.of()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("identificador");
            assertThatThrownBy(() -> CalibrationTemplate.rehydrate(
                            UUID.randomUUID(), NOMBRE, null, true, METODO, List.of(), List.of()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("familia");
        }

        @Test
        @DisplayName("una vigente con parámetros está declarada; una retirada no, aunque los conserve")
        void declaradaSiVigente() {
            CalibrationParameter parametro = new CalibrationParameter(UUID.randomUUID(), "Temperatura", unidad, 1, false,
                    List.of());

            assertThat(CalibrationTemplate.rehydrate(UUID.randomUUID(), NOMBRE, CalibrationFamily.TERMOMETRIA, true,
                    METODO, List.of(parametro), List.of()).declarada()).isTrue();
            assertThat(CalibrationTemplate.rehydrate(UUID.randomUUID(), NOMBRE, CalibrationFamily.TERMOMETRIA, false,
                    METODO, List.of(parametro), List.of()).declarada()).isFalse();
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
            CalibrationTemplate plantilla = crear(" " + "m".repeat(2000) + " ", List.of(parametro("n".repeat(80))));
            CalibrationTemplate balanza = crear(METODO, List.of(parametro("Masa",
                    posiciones("1", posicion("p".repeat(60), "1"), posicion("Borde", "1")))));

            assertThat(plantilla.getMetodo()).hasSize(2000);
            assertThat(plantilla.getParametros().getFirst().nombre()).hasSize(80);
            assertThat(balanza.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().posicion())
                    .hasSize(60);
        }

        @Test
        @DisplayName("la carga de las posiciones también cabe en numeric(14, 6): seis decimales y ocho enteros")
        void escalaDeLaCarga() {
            CalibrationTemplate plantilla = crear(METODO, List.of(parametro("Masa",
                    posiciones("99999999.999999", posicion("Centro", "1"), posicion("Borde", "1")))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().carga())
                    .isEqualByComparingTo("99999999.999999");
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa",
                            posiciones("0.0000001", posicion("Centro", "1"), posicion("Borde", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("6 decimales");
            assertThatThrownBy(() -> crear(METODO, List.of(parametro("Masa",
                            posiciones("100000000", posicion("Centro", "1"), posicion("Borde", "1"))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("8 cifras enteras");
        }

        @Test
        @DisplayName("el valor negativo más grande y el error más pequeño que cabe en la columna se aceptan")
        void extremosNegativos() {
            CalibrationTemplate plantilla = crear(METODO, List.of(parametro("Temperatura",
                    exactitud(valor("-99999999.999999", "0.000001")))));

            assertThat(plantilla.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().valor())
                    .isEqualByComparingTo("-99999999.999999");
        }
    }
    @Nested
    @DisplayName("las reglas de la familia (V75)")
    class Familia {

        private TestDraft lasPosiciones() {
            return posiciones("50", posicion("Centro", "1"), posicion("Borde", "1"));
        }

        @Test
        @DisplayName("la prueba de posiciones no cabe en termometría, ni al crear ni al declarar")
        void posicionesEnTermometria() {
            assertThatThrownBy(() -> CalibrationTemplate.create(NOMBRE, CalibrationFamily.TERMOMETRIA, METODO,
                            List.of(parametro("Temperatura", exactitud(valor("1", "1")), lasPosiciones()))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("posiciones");
            CalibrationTemplate termometro = declarada(parametro("Temperatura", exactitud(valor("1", "1"))));
            assertThatThrownBy(() -> termometro.declare(NOMBRE, METODO,
                            List.of(parametro("Temperatura", exactitud(valor("1", "1")), lasPosiciones()))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La prueba de posiciones no cabe en una calibración de «Termohigrómetros y"
                            + " termómetros»: «Temperatura»");
            assertThat(termometro.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("cada familia tiene la etiqueta con que se nombra en pantalla y en los mensajes")
        void etiquetas() {
            assertThat(CalibrationFamily.BALANZAS.etiqueta()).isEqualTo("Balanzas, básculas y grameras");
            assertThat(CalibrationFamily.TERMOMETRIA.etiqueta()).isEqualTo("Termohigrómetros y termómetros");
        }

        @Test
        @DisplayName("una unidad sin magnitud conocida no es de ninguna familia")
        void sinMagnitud() {
            assertThat(CalibrationFamily.BALANZAS.admiteMagnitud(null)).isFalse();
            assertThat(CalibrationFamily.TERMOMETRIA.admiteMagnitud(null)).isFalse();
            assertThat(CalibrationFamily.TERMOMETRIA.admiteMagnitud("humedad_relativa")).isTrue();
        }

        @Test
        @DisplayName("en balanzas caben las tres pruebas en su único parámetro, «Masa»")
        void balanzaConPosiciones() {
            CalibrationTemplate balanza = CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa", exactitud(valor("1", "1")), lasPosiciones(),
                            repetibilidad(10, valor("1", "1")))));

            assertThat(balanza.getParametros()).singleElement().satisfies(masa -> assertThat(masa.pruebas())
                    .extracting(CalibrationTest::forma).containsExactly(CalibrationShape.EXACTITUD,
                            CalibrationShape.POSICIONES, CalibrationShape.REPETIBILIDAD));
        }

        @Test
        @DisplayName("una calibración de balanzas tiene exactamente un parámetro: dos se rechazan")
        void balanzaDosParametros() {
            assertThatThrownBy(() -> CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                            List.of(parametro("Masa"), parametro("Tara"))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Una calibración de «Balanzas, básculas y grameras» tiene un solo parámetro, llamado"
                            + " «Masa»");
            CalibrationTemplate balanza = CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa")));
            assertThatThrownBy(() -> balanza.declare(NOMBRE, METODO,
                            List.of(comoEstaba(balanza.getParametros().getFirst()), parametro("Tara"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("un solo parámetro");
        }

        @Test
        @DisplayName("el parámetro de una balanza se llama «Masa», exacto: otro nombre se rechaza, y renombrarlo también")
        void balanzaSeLlamaMasa() {
            assertThatThrownBy(() -> CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                            List.of(parametro("Peso"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("«Masa»");
            assertThatThrownBy(() -> CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                            List.of(parametro("masa"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("«Masa»");
            CalibrationTemplate balanza = CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro(" Masa ")));
            assertThat(balanza.getParametros().getFirst().nombre()).isEqualTo("Masa");
            UUID masa = balanza.getParametros().getFirst().id();
            assertThatThrownBy(() -> balanza.declare(NOMBRE, METODO, List.of(conId(masa, "Masa en balanza"))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("«Masa»");
        }

        @Test
        @DisplayName("en termometría caben varios parámetros con el nombre que se quiera")
        void termometriaLibre() {
            CalibrationTemplate termometro = CalibrationTemplate.create(NOMBRE, CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura"), parametro("Humedad relativa"), parametro("Temperatura 2")));

            assertThat(termometro.getParametros()).hasSize(3);
        }

        @Test
        @DisplayName("la familia no cambia al declarar: no es parte de lo que se declara")
        void laFamiliaNoCambia() {
            CalibrationTemplate balanza = CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa")));

            balanza.declare("Gramera", METODO, List.of(comoEstaba(balanza.getParametros().getFirst())));

            assertThat(balanza.getFamilia()).isEqualTo(CalibrationFamily.BALANZAS);
        }
    }

    @Nested
    @DisplayName("la repetibilidad de cada familia (2026-12-15)")
    class RepetibilidadDeLaFamilia {

        private static final String BALANZAS = "Balanzas, básculas y grameras";
        private static final String TERMOMETRIA = "Termohigrómetros y termómetros";

        private static PointDraft[] puntos(int cuantos) {
            PointDraft[] puntos = new PointDraft[cuantos];
            for (int i = 0; i < cuantos; i++) {
                puntos[i] = valor(String.valueOf(10 * (i + 1)), "1");
            }

            return puntos;
        }

        private CalibrationTemplate balanza(TestDraft... pruebas) {
            return CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa", pruebas)));
        }

        private CalibrationTemplate termometro(TestDraft... pruebas) {
            return CalibrationTemplate.create(NOMBRE, CalibrationFamily.TERMOMETRIA, METODO,
                    List.of(parametro("Temperatura", pruebas)));
        }

        private static CalibrationTest repetibilidadDe(CalibrationTemplate plantilla) {
            return plantilla.getParametros().getFirst().pruebas().stream()
                    .filter(prueba -> prueba.forma() == CalibrationShape.REPETIBILIDAD)
                    .findFirst()
                    .orElseThrow();
        }

        /** Una balanza guardada antes de la regla: «Masa» con una repetibilidad de 3 lecturas en 4 puntos. */
        private CalibrationTemplate balanzaDeAntes() {
            List<CalibrationPoint> cuatro = List.of(
                    new CalibrationPoint(UUID.randomUUID(), 1, n("10.000000"), null, n("1.000000"), false),
                    new CalibrationPoint(UUID.randomUUID(), 2, n("20.000000"), null, n("1.000000"), false),
                    new CalibrationPoint(UUID.randomUUID(), 3, n("30.000000"), null, n("1.000000"), false),
                    new CalibrationPoint(UUID.randomUUID(), 4, n("40.000000"), null, n("1.000000"), false));

            return CalibrationTemplate.rehydrate(UUID.randomUUID(), NOMBRE, CalibrationFamily.BALANZAS, true, METODO,
                    List.of(new CalibrationParameter(UUID.randomUUID(), "Masa", unidad, 1, false, List.of(
                            new CalibrationTest(UUID.randomUUID(), CalibrationShape.REPETIBILIDAD, 3, null, cuatro)))),
                    List.of(tipo));
        }

        @Test
        @DisplayName("cada familia dice sus límites: las dos de 5 a 10 lecturas y 3 puntos")
        void limites() {
            assertThat(CalibrationFamily.BALANZAS.repeticionesMinimas()).isEqualTo(5);
            assertThat(CalibrationFamily.BALANZAS.repeticionesMaximas()).isEqualTo(10);
            assertThat(CalibrationFamily.BALANZAS.puntosDeRepetibilidad()).isEqualTo(3);
            assertThat(CalibrationFamily.TERMOMETRIA.repeticionesMinimas()).isEqualTo(5);
            assertThat(CalibrationFamily.TERMOMETRIA.repeticionesMaximas()).isEqualTo(10);
            assertThat(CalibrationFamily.TERMOMETRIA.puntosDeRepetibilidad()).isEqualTo(3);
        }

        @Test
        @DisplayName("en balanzas 5 y 10 lecturas caben")
        void balanzaBordesQueCaben() {
            assertThat(repetibilidadDe(balanza(repetibilidad(5, puntos(1)))).repeticiones()).isEqualTo(5);
            assertThat(repetibilidadDe(balanza(repetibilidad(10, puntos(1)))).repeticiones()).isEqualTo(10);
        }

        @Test
        @DisplayName("en balanzas 4 y 11 lecturas se rechazan, con el intervalo y la familia en el mensaje")
        void balanzaBordesQueNoCaben() {
            assertThatThrownBy(() -> balanza(repetibilidad(4, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Masa» lee entre 5 y 10 veces por punto en una calibración de «"
                            + BALANZAS + "»");
            assertThatThrownBy(() -> balanza(repetibilidad(11, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Masa» lee entre 5 y 10 veces por punto en una calibración de «"
                            + BALANZAS + "»");
        }

        @Test
        @DisplayName("en balanzas fuera de los topes generales sigue el mensaje general: 1 y 31 lecturas")
        void balanzaFueraDeLosGenerales() {
            assertThatThrownBy(() -> balanza(repetibilidad(1, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Masa» lee entre 2 y 30 veces por punto");
            assertThatThrownBy(() -> balanza(repetibilidad(31, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Masa» lee entre 2 y 30 veces por punto");
        }

        @Test
        @DisplayName("en balanzas la repetibilidad tiene 3 puntos como mucho: 3 caben y 4 se rechazan")
        void balanzaPuntos() {
            assertThat(repetibilidadDe(balanza(repetibilidad(10, puntos(3)))).puntos()).hasSize(3);
            assertThatThrownBy(() -> balanza(repetibilidad(10, puntos(4))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Masa» tiene como mucho 3 puntos en una calibración de «"
                            + BALANZAS + "»");
        }

        @Test
        @DisplayName("en balanzas la exactitud y las posiciones no tienen ese tope: 4 puntos de exactitud caben")
        void balanzaExactitudSinTope() {
            CalibrationTemplate plantilla = balanza(exactitud(puntos(4)),
                    posiciones("50", posicion("Centro", "1"), posicion("Borde", "1"), posicion("Atrás", "1"),
                            posicion("Delante", "1")),
                    repetibilidad(5, puntos(3)));

            assertThat(plantilla.getParametros().getFirst().pruebas())
                    .extracting(prueba -> prueba.puntos().size()).containsExactly(4, 4, 3);
        }

        @Test
        @DisplayName("en termometría, lo mismo que en balanzas: 5 y 10 lecturas y 3 puntos caben; 4, 11 y 4 puntos no")
        void termometria() {
            assertThat(repetibilidadDe(termometro(repetibilidad(5, puntos(1)))).repeticiones()).isEqualTo(5);
            assertThat(repetibilidadDe(termometro(repetibilidad(10, puntos(1)))).repeticiones()).isEqualTo(10);
            assertThat(repetibilidadDe(termometro(repetibilidad(10, puntos(3)))).puntos()).hasSize(3);
            assertThatThrownBy(() -> termometro(repetibilidad(4, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Temperatura» lee entre 5 y 10 veces por punto en una calibración"
                            + " de «" + TERMOMETRIA + "»");
            assertThatThrownBy(() -> termometro(repetibilidad(11, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Temperatura» lee entre 5 y 10 veces por punto en una calibración"
                            + " de «" + TERMOMETRIA + "»");
            assertThatThrownBy(() -> termometro(repetibilidad(10, puntos(4))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Temperatura» tiene como mucho 3 puntos en una calibración de «"
                            + TERMOMETRIA + "»");
            assertThatThrownBy(() -> termometro(repetibilidad(31, puntos(1))))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La repetibilidad de «Temperatura» lee entre 2 y 30 veces por punto");
        }

        @Test
        @DisplayName("en termometría la exactitud no tiene ese tope: 5 puntos de exactitud caben con 3 de repetibilidad")
        void termometriaExactitudSinTope() {
            CalibrationTemplate plantilla = termometro(exactitud(puntos(5)), repetibilidad(10, puntos(3)));

            assertThat(plantilla.getParametros().getFirst().pruebas())
                    .extracting(prueba -> prueba.puntos().size()).containsExactly(5, 3);
        }

        @Test
        @DisplayName("declarar una balanza fuera de los límites se rechaza y no cambia nada ni emite")
        void declararFuera() {
            CalibrationTemplate plantilla = balanza(repetibilidad(10, puntos(3)));
            plantilla.pullEvents();
            List<CalibrationParameter> antes = plantilla.getParametros();

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO,
                            List.of(parametro("Masa", repetibilidad(4, puntos(3))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("entre 5 y 10");
            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO,
                            List.of(parametro("Masa", repetibilidad(10, puntos(4))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("como mucho 3 puntos");

            assertThat(plantilla.getParametros()).isEqualTo(antes);
            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("los puntos retirados al volver a declarar no cuentan: cambiar los 3 puntos por otros 3 cabe")
        void retiradosNoCuentan() {
            CalibrationTemplate plantilla = balanza(repetibilidad(10, puntos(3)));
            CalibrationParameter masa = plantilla.getParametros().getFirst();

            plantilla.declare(NOMBRE, METODO, List.of(conId(masa.id(), "Masa",
                    repetibilidad(10, valor("15", "1"), valor("25", "1"), valor("35", "1")))));

            assertThat(repetibilidadDe(plantilla).puntos()).hasSize(3)
                    .extracting(CalibrationPoint::valor).containsExactly(n("15.000000"), n("25.000000"), n("35.000000"));
        }

        @Test
        @DisplayName("una balanza guardada fuera de los límites se lee entera, y se corrige al volver a declararla")
        void rehidratarNoValida() {
            CalibrationTemplate plantilla = balanzaDeAntes();

            CalibrationTest repetibilidad = repetibilidadDe(plantilla);
            assertThat(repetibilidad.repeticiones()).isEqualTo(3);
            assertThat(repetibilidad.puntos()).hasSize(4);
            assertThat(plantilla.declarada()).isTrue();

            ParameterDraft comoEsta = comoEstaba(plantilla.getParametros().getFirst());
            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, List.of(comoEsta)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("entre 5 y 10");
            assertThat(plantilla.getParametros().getFirst().pruebas()).containsExactly(repetibilidad);

            UUID masa = plantilla.getParametros().getFirst().id();
            plantilla.declare(NOMBRE, METODO, List.of(conId(masa, "Masa", repetibilidad(5, puntos(3)))));
            assertThat(repetibilidadDe(plantilla).repeticiones()).isEqualTo(5);
            assertThat(repetibilidadDe(plantilla).puntos()).hasSize(3);
        }

        @Test
        @DisplayName("duplicar una balanza dentro de los límites da otra igual, y la copia se declara con las mismas"
                + " reglas")
        void duplicar() {
            CalibrationTemplate original = balanza(repetibilidad(5, puntos(3)));
            CalibrationTemplate copia = original.copy("Gramera");

            assertThat(repetibilidadDe(copia).repeticiones()).isEqualTo(5);
            assertThat(repetibilidadDe(copia).puntos()).hasSize(3);
            UUID masa = copia.getParametros().getFirst().id();
            assertThatThrownBy(() -> copia.declare("Gramera", METODO,
                            List.of(conId(masa, "Masa", repetibilidad(11, puntos(3))))))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("entre 5 y 10");
        }
    }

    @Nested
    @DisplayName("retirar (V75)")
    class Retirar {

        @Test
        @DisplayName("la deja retirada, sin tipos y sin declarar, conserva sus parámetros y emite con los tipos quitados")
        void retirar() {
            UUID tipoA = UUID.randomUUID();
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            plantilla.assignTypes(List.of(tipoA, tipo));
            plantilla.pullEvents();
            List<CalibrationParameter> parametros = plantilla.getParametros();

            plantilla.retire();

            assertThat(plantilla.isEstadoActivo()).isFalse();
            assertThat(plantilla.declarada()).isFalse();
            assertThat(plantilla.getTipos()).isEmpty();
            assertThat(plantilla.getParametros()).isEqualTo(parametros);
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateDeactivatedEvent.class, evento -> {
                        assertThat(evento.payload().idPlantilla()).isEqualTo(plantilla.getId());
                        assertThat(evento.payload().tiposQuitados()).containsExactlyInAnyOrder(tipoA, tipo);
                    });
        }

        @Test
        @DisplayName("retirar la que ya lo está no emite nada")
        void idempotente() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            plantilla.retire();
            plantilla.pullEvents();

            plantilla.retire();

            assertThat(plantilla.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("una retirada no se declara, no se duplica ni se le asocian tipos")
        void retiradaNoCambia() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            List<ParameterDraft> igual = plantilla.getParametros().stream().map(CalibrationTemplateTest::comoEstaba)
                    .toList();
            plantilla.retire();

            assertThatThrownBy(() -> plantilla.declare(NOMBRE, METODO, igual))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("retirada");
            assertThatThrownBy(() -> plantilla.copy("Copia"))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("retirada");
            assertThatThrownBy(() -> plantilla.assignTypes(List.of(tipo)))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("retirada");
        }
    }

    @Nested
    @DisplayName("los tipos de la calibración (V75)")
    class Tipos {

        @Test
        @DisplayName("sustituye el conjunto y emite qué tipos entraron y cuáles salieron")
        void sustituye() {
            UUID tipoA = UUID.randomUUID();
            UUID tipoB = UUID.randomUUID();
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            plantilla.assignTypes(List.of(tipoA, tipo));
            plantilla.pullEvents();

            plantilla.assignTypes(List.of(tipo, tipoB));

            assertThat(plantilla.getTipos()).containsExactlyInAnyOrder(tipo, tipoB);
            assertThat(plantilla.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateTypesAssignedEvent.class, evento -> {
                        assertThat(evento.payload().anadidos()).containsExactly(tipoB);
                        assertThat(evento.payload().quitados()).containsExactly(tipoA);
                    });
        }

        @Test
        @DisplayName("el mismo conjunto, en otro orden, no emite nada; la lista vacía los quita todos")
        void mismoConjunto() {
            UUID tipoA = UUID.randomUUID();
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            plantilla.assignTypes(List.of(tipoA, tipo));
            plantilla.pullEvents();

            plantilla.assignTypes(List.of(tipo, tipoA));
            assertThat(plantilla.pullEvents()).isEmpty();

            plantilla.assignTypes(List.of());
            assertThat(plantilla.getTipos()).isEmpty();
            assertThat(plantilla.pullEvents()).hasSize(1);
        }

        @Test
        @DisplayName("la lista no falta, no repite tipos, no lleva nulos y no pasa de 500")
        void validaLaLista() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            List<UUID> conNulo = new java.util.ArrayList<>();
            conNulo.add(null);

            assertThatThrownBy(() -> plantilla.assignTypes(null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no faltar");
            assertThatThrownBy(() -> plantilla.assignTypes(List.of(tipo, tipo)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
            assertThatThrownBy(() -> plantilla.assignTypes(conNulo))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("identificador");
            List<UUID> quinientos = java.util.stream.Stream.generate(UUID::randomUUID).limit(500).toList();
            plantilla.assignTypes(quinientos);
            assertThat(plantilla.getTipos()).hasSize(500);
            List<UUID> quinientosUno = new java.util.ArrayList<>(quinientos);
            quinientosUno.add(UUID.randomUUID());
            assertThatThrownBy(() -> plantilla.assignTypes(quinientosUno))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("500");
        }

        @Test
        @DisplayName("lo que entrega no se puede alterar")
        void copiaInmutable() {
            CalibrationTemplate plantilla = declarada(parametro("Temperatura"));
            plantilla.assignTypes(List.of(tipo));

            assertThatThrownBy(() -> plantilla.getTipos().clear()).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("duplicar (V75)")
    class Duplicar {

        @Test
        @DisplayName("la copia tiene otro nombre e identificadores nuevos en todo, la misma familia, método y puntos,"
                + " y ningún tipo")
        void copia() {
            CalibrationTemplate original = CalibrationTemplate.create(NOMBRE, CalibrationFamily.BALANZAS, METODO,
                    List.of(parametro("Masa", exactitud(valor("40", "0.5"), valor("120", "1")),
                            posiciones("50", posicion("Centro", "1"), posicion("Borde", "1")),
                            repetibilidad(10, valor("100", "1")))));
            original.assignTypes(List.of(tipo));
            original.pullEvents();

            CalibrationTemplate copia = original.copy("  Gramera, 100 a 5000 g ");

            assertThat(copia.getId()).isNotEqualTo(original.getId());
            assertThat(copia.getNombre()).isEqualTo("Gramera, 100 a 5000 g");
            assertThat(copia.getFamilia()).isEqualTo(CalibrationFamily.BALANZAS);
            assertThat(copia.getMetodo()).isEqualTo(METODO);
            assertThat(copia.isEstadoActivo()).isTrue();
            assertThat(copia.getTipos()).isEmpty();
            assertThat(ids(copia)).doesNotContainAnyElementsOf(ids(original));
            assertThat(copia.getParametros()).hasSameSizeAs(original.getParametros());
            for (int i = 0; i < copia.getParametros().size(); i++) {
                assertThat(comoEstaba(copia.getParametros().get(i))).usingRecursiveComparison().ignoringFields("id")
                        .isEqualTo(comoEstaba(original.getParametros().get(i)));
                assertThat(copia.getParametros().get(i).orden()).isEqualTo(original.getParametros().get(i).orden());
            }
            assertThat(copia.pullEvents()).singleElement()
                    .isInstanceOfSatisfying(CalibrationTemplateCreatedEvent.class, evento -> {
                        assertThat(evento.payload().idPlantilla()).isEqualTo(copia.getId());
                        assertThat(evento.payload().idOriginal()).isEqualTo(original.getId());
                    });
            assertThat(original.pullEvents()).isEmpty();
            assertThat(original.getTipos()).containsExactly(tipo);
        }

        @Test
        @DisplayName("la copia necesita su nombre")
        void nombre() {
            CalibrationTemplate original = declarada(parametro("Temperatura"));

            assertThatThrownBy(() -> original.copy(" ")).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("nombre");
        }

        /** Todos los identificadores de la calibración: suya, de sus parámetros, pruebas y puntos. */
        private List<UUID> ids(CalibrationTemplate plantilla) {
            List<UUID> todos = new java.util.ArrayList<>();
            todos.add(plantilla.getId());
            for (CalibrationParameter parametro : plantilla.getParametros()) {
                todos.add(parametro.id());
                for (CalibrationTest prueba : parametro.pruebas()) {
                    todos.add(prueba.id());
                    prueba.puntos().forEach(punto -> todos.add(punto.id()));
                }
            }

            return todos;
        }
    }

    @Nested
    @DisplayName("la de un tipo que no se calibra (V75)")
    class SinDeclarar {

        @Test
        @DisplayName("no tiene identidad, nombre, familia, método, parámetros ni tipos, y no está declarada")
        void vacia() {
            CalibrationTemplate sinDeclarar = CalibrationTemplate.undeclared();

            assertThat(sinDeclarar.getId()).isNull();
            assertThat(sinDeclarar.getNombre()).isNull();
            assertThat(sinDeclarar.getFamilia()).isNull();
            assertThat(sinDeclarar.getMetodo()).isNull();
            assertThat(sinDeclarar.isEstadoActivo()).isFalse();
            assertThat(sinDeclarar.getParametros()).isEmpty();
            assertThat(sinDeclarar.getTipos()).isEmpty();
            assertThat(sinDeclarar.declarada()).isFalse();
        }

        @Test
        @DisplayName("no se declara, no se duplica ni se le asocian tipos")
        void noCambia() {
            CalibrationTemplate sinDeclarar = CalibrationTemplate.undeclared();

            assertThatThrownBy(() -> sinDeclarar.declare(NOMBRE, METODO, List.of(parametro("Temperatura"))))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> sinDeclarar.copy("Copia")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> sinDeclarar.assignTypes(List.of(tipo))).isInstanceOf(IllegalStateException.class);
        }
    }
}
