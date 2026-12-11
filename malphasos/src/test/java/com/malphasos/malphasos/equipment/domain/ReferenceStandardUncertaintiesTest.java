package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesClearedEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUpdatedEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La incertidumbre del certificado de un equipo patrón (V70): una por unidad, entera, y ligada al certificado. */
class ReferenceStandardUncertaintiesTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);

    private final UUID gramo = UUID.randomUUID();
    private final UUID kilo = UUID.randomUUID();

    private static BigDecimal n(String valor) {
        return new BigDecimal(valor);
    }

    /** Con la escala de la base —seis y dos decimales—, que es la que el agregado guarda. */
    private static StandardUncertainty u(UUID unidad, String incertidumbre, String k) {
        return new StandardUncertainty(unidad, n(incertidumbre).setScale(6), n(k).setScale(2));
    }

    /** Tal como llega, sin ajustar la escala. */
    private static StandardUncertainty crudo(UUID unidad, String incertidumbre, String k) {
        return new StandardUncertainty(unidad, n(incertidumbre), n(k));
    }

    private ReferenceStandard patron() {
        ReferenceStandard patron = ReferenceStandard.create(
                "Juego de pesas", "Kern", "SN-1", "CAL-1", VENCE, ReferenceStandardSheet.VACIA);
        patron.pullEvents();

        return patron;
    }

    private void rechaza(StandardUncertainty incertidumbre, String mensaje) {
        assertThatThrownBy(() -> patron().declareUncertainties(List.of(incertidumbre)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(mensaje);
    }

    @Test
    @DisplayName("un patrón nace sin incertidumbres")
    void nace() {
        assertThat(patron().getIncertidumbres()).isEmpty();
    }

    @Test
    @DisplayName("declarar fija la lista y emite un evento con el patrón y cuántas son")
    void declarar() {
        ReferenceStandard patron = patron();

        patron.declareUncertainties(List.of(u(gramo, "0.0005", "2"), u(kilo, "0.3", "2.05")));

        assertThat(patron.getIncertidumbres()).containsExactlyInAnyOrder(
                u(gramo, "0.0005", "2"), u(kilo, "0.3", "2.05"));
        assertThat(patron.pullEvents()).singleElement()
                .isInstanceOfSatisfying(ReferenceStandardUncertaintiesDeclaredEvent.class, evento -> {
                    assertThat(evento.payload().idEquipoPatron()).isEqualTo(patron.getId());
                    assertThat(evento.payload().incertidumbres()).isEqualTo(2);
                });
    }

    @Test
    @DisplayName("declarar reemplaza la lista entera: lo que no va, se quita")
    void reemplaza() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2"), u(kilo, "0.2", "2")));
        patron.pullEvents();

        patron.declareUncertainties(List.of(u(kilo, "0.25", "2")));

        assertThat(patron.getIncertidumbres()).containsExactly(u(kilo, "0.25", "2"));
        assertThat(patron.pullEvents()).hasSize(1);
    }

    @Test
    @DisplayName("una lista vacía las quita todas, y lo anuncia")
    void vaciar() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        patron.pullEvents();

        patron.declareUncertainties(List.of());

        assertThat(patron.getIncertidumbres()).isEmpty();
        assertThat(patron.pullEvents()).singleElement()
                .isInstanceOfSatisfying(ReferenceStandardUncertaintiesDeclaredEvent.class,
                        evento -> assertThat(evento.payload().incertidumbres()).isZero());
    }

    @Test
    @DisplayName("lo mismo en otro orden o con otra escala no es un cambio y no emite")
    void loMismoNoEmite() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2"), u(kilo, "0.2", "2")));
        patron.pullEvents();

        patron.declareUncertainties(List.of(u(kilo, "0.200000", "2.00"), u(gramo, "0.1", "2")));

        assertThat(patron.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("declarar nada sobre nada no emite")
    void vacioSobreVacio() {
        ReferenceStandard patron = patron();

        patron.declareUncertainties(List.of());

        assertThat(patron.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("un patrón retirado no declara incertidumbres, ni siquiera vaciarlas, y no cambia nada")
    void retirado() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        patron.deactivate();
        patron.pullEvents();

        assertThatThrownBy(() -> patron.declareUncertainties(List.of(u(kilo, "0.2", "2"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        assertThatThrownBy(() -> patron.declareUncertainties(List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        assertThat(patron.getIncertidumbres()).containsExactly(u(gramo, "0.1", "2"));
        assertThat(patron.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("la lista no puede faltar, ni traer elementos vacíos ni sin unidad")
    void listaYElementos() {
        assertThatThrownBy(() -> patron().declareUncertainties(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no faltar");
        assertThatThrownBy(() -> patron().declareUncertainties(java.util.Arrays.asList((StandardUncertainty) null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unidad");
        rechaza(new StandardUncertainty(null, n("1"), n("2")), "unidad");
    }

    @Test
    @DisplayName("50 incertidumbres caben y 51 no")
    void tope() {
        List<StandardUncertainty> cincuenta = java.util.stream.Stream.generate(UUID::randomUUID).limit(50)
                .map(unidad -> u(unidad, "0.1", "2")).toList();
        ReferenceStandard patron = patron();

        patron.declareUncertainties(cincuenta);

        assertThat(patron.getIncertidumbres()).hasSize(50);
        List<StandardUncertainty> cincuentaYUna = new java.util.ArrayList<>(cincuenta);
        cincuentaYUna.add(u(UUID.randomUUID(), "0.1", "2"));
        assertThatThrownBy(() -> patron().declareUncertainties(cincuentaYUna))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("50 incertidumbres");
    }

    @Test
    @DisplayName("una sola incertidumbre por unidad: sin rangos")
    void unaPorUnidad() {
        assertThatThrownBy(() -> patron().declareUncertainties(List.of(u(gramo, "0.1", "2"), u(gramo, "0.2", "2"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos incertidumbres");
    }

    @Test
    @DisplayName("la incertidumbre es mayor que cero y viene dicha")
    void incertidumbrePositiva() {
        rechaza(u(gramo, "0", "2"), "mayor que cero");
        rechaza(u(gramo, "-0.1", "2"), "mayor que cero");
        rechaza(new StandardUncertainty(gramo, null, n("2")), "incertidumbre");
    }

    @Test
    @DisplayName("el factor de cobertura no baja de 1, y 1 sí vale")
    void factorDeCobertura() {
        ReferenceStandard patron = patron();

        patron.declareUncertainties(List.of(u(gramo, "0.1", "1")));

        assertThat(patron.getIncertidumbres()).hasSize(1);
        rechaza(crudo(gramo, "0.1", "0.99"), "no baja de 1");
        rechaza(new StandardUncertainty(gramo, n("0.1"), null), "factor de cobertura");
    }

    @Test
    @DisplayName("los números caben en la base: seis decimales y ocho enteros la incertidumbre, dos y dos el factor")
    void escalas() {
        patron().declareUncertainties(List.of(u(gramo, "99999999.999999", "99.99")));

        rechaza(crudo(gramo, "0.0000001", "2"), "6 decimales");
        rechaza(u(gramo, "100000000", "2"), "8 cifras enteras");
        rechaza(crudo(gramo, "0.1", "2.001"), "2 decimales");
        rechaza(u(gramo, "0.1", "100"), "2 cifras enteras");
    }

    @Test
    @DisplayName("cambiar el número del certificado borra las incertidumbres y lo registra en un evento aparte")
    void cambiarElCertificadoLasBorra() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2"), u(kilo, "0.2", "2")));
        patron.pullEvents();

        patron.update("Juego de pesas", "Kern", "SN-1", "CAL-2", VENCE.plusYears(1), ReferenceStandardSheet.VACIA);

        assertThat(patron.getIncertidumbres()).isEmpty();
        assertThat(patron.pullEvents()).satisfiesExactly(
                actualizado -> assertThat(actualizado).isInstanceOf(ReferenceStandardUpdatedEvent.class),
                borradas -> assertThat(borradas).isInstanceOfSatisfying(
                        ReferenceStandardUncertaintiesClearedEvent.class, evento -> {
                            assertThat(evento.payload().idEquipoPatron()).isEqualTo(patron.getId());
                            assertThat(evento.payload().certificadoAnterior()).isEqualTo("CAL-1");
                            assertThat(evento.payload().certificadoNuevo()).isEqualTo("CAL-2");
                            assertThat(evento.payload().borradas()).isEqualTo(2);
                        }));
    }

    @Test
    @DisplayName("renovar solo el vencimiento, o corregir otro dato, conserva las incertidumbres")
    void otrosCambiosLasConservan() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        patron.pullEvents();

        patron.update("Juego de pesas F1", "Kern", "SN-1", "CAL-1", VENCE.plusYears(1), ReferenceStandardSheet.VACIA);

        assertThat(patron.getIncertidumbres()).containsExactly(u(gramo, "0.1", "2"));
        assertThat(patron.pullEvents()).singleElement().isInstanceOf(ReferenceStandardUpdatedEvent.class);
    }

    @Test
    @DisplayName("cambiar el certificado de un patrón que no declaraba nada no anuncia un borrado")
    void sinNadaQueBorrar() {
        ReferenceStandard patron = patron();

        patron.update("Juego de pesas", "Kern", "SN-1", "CAL-2", VENCE, ReferenceStandardSheet.VACIA);

        assertThat(patron.pullEvents()).singleElement().isInstanceOf(ReferenceStandardUpdatedEvent.class);
    }

    @Test
    @DisplayName("rehidratar conserva las incertidumbres sin emitir, y lo que entrega no se puede alterar")
    void rehidratar() {
        ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "S", "C", VENCE,
                ReferenceStandardSheet.VACIA, true, List.of(u(gramo, "0.1", "2")));

        assertThat(patron.getIncertidumbres()).containsExactly(u(gramo, "0.1", "2"));
        assertThat(patron.pullEvents()).isEmpty();
        assertThatThrownBy(() -> patron.getIncertidumbres().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("el mismo certificado con espacios alrededor no es otro número: conserva las incertidumbres")
    void elMismoNumeroConEspacios() {
        ReferenceStandard patron = patron();
        patron.declareUncertainties(List.of(u(gramo, "0.1", "2")));
        patron.pullEvents();

        patron.update("Juego de pesas", "Kern", "SN-1", "  CAL-1  ", VENCE.plusYears(1), ReferenceStandardSheet.VACIA);

        assertThat(patron.getIncertidumbres()).containsExactly(u(gramo, "0.1", "2"));
        assertThat(patron.pullEvents()).singleElement().isInstanceOf(ReferenceStandardUpdatedEvent.class);
    }

    @Test
    @DisplayName("otra capitalización del número del certificado sí es otro número y borra las incertidumbres")
    void otraCapitalizacionEsOtroNumero() {
        ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "S", "cal-1", VENCE,
                ReferenceStandardSheet.VACIA, true, List.of(u(gramo, "0.1", "2")));

        patron.update("Pesas", null, "S", "CAL-1", VENCE, ReferenceStandardSheet.VACIA);

        assertThat(patron.getIncertidumbres()).isEmpty();
    }

    /** Un patrón rehidratado con una incertidumbre en gramos. */
    private ReferenceStandard conU(boolean activo) {
        return ReferenceStandard.rehydrate(UUID.randomUUID(), "Juego de pesas", "Kern", "SN-1", "CAL-1", VENCE,
                ReferenceStandardSheet.VACIA, activo, List.of(u(gramo, "0.5", "2")));
    }

    @Test
    @DisplayName("la incertidumbre en una unidad es la que el certificado declara para esa unidad, y ninguna en otra")
    void incertidumbreEnUnaUnidad() {
        assertThat(conU(true).incertidumbreEn(gramo)).contains(u(gramo, "0.5", "2"));
        assertThat(conU(true).incertidumbreEn(kilo)).isEmpty();
    }

    @Test
    @DisplayName("calibra en una unidad un día si está activo, vigente ese día —el del vencimiento vale— y declara U en ella")
    void calibraEnUnaUnidad() {
        assertThat(conU(true).incertidumbreParaCalibrarEl(VENCE, gramo)).contains(u(gramo, "0.5", "2"));
    }

    @Test
    @DisplayName("no calibra en una unidad en la que no declara U")
    void noCalibraSinUEnLaUnidad() {
        assertThat(conU(true).incertidumbreParaCalibrarEl(VENCE, kilo)).isEmpty();
    }

    @Test
    @DisplayName("no calibra con el certificado vencido, aunque declare U en la unidad")
    void noCalibraVencido() {
        assertThat(conU(true).incertidumbreParaCalibrarEl(VENCE.plusDays(1), gramo)).isEmpty();
    }

    @Test
    @DisplayName("no calibra retirado, aunque esté vigente y declare U en la unidad")
    void noCalibraRetirado() {
        assertThat(conU(false).incertidumbreParaCalibrarEl(VENCE, gramo)).isEmpty();
    }
}
