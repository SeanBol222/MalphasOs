package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSnapshots;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La fotografía de la plantilla: lo que el reporte lee en vivo y lo que el cierre congela. */
class CalibrationSnapshotsTest {

    private final MetrologyCatalogServicePort metrologia = mock(MetrologyCatalogServicePort.class);
    private final CalibrationSnapshots fotografiador = new CalibrationSnapshots(metrologia);

    private void laUnidadEs(String simbolo) {
        when(metrologia.findUnitById(UnaPlantilla.UNIDAD)).thenReturn(
                new MeasurementUnit(UnaPlantilla.UNIDAD, UUID.randomUUID(), simbolo, "nombre", true));
    }

    @Test
    @DisplayName("copia el metodo, los parametros con el simbolo de su unidad, las pruebas y los puntos con su EMP")
    void copiaLaPlantilla() {
        laUnidadEs("%HR");
        CalibrationTemplate plantilla = UnaPlantilla.completa();

        CalibrationSnapshot foto = fotografiador.of(plantilla);

        assertThat(foto.metodo()).isEqualTo("Comparacion directa contra el patron");
        assertThat(foto.reglaDecision()).isEqualTo(CalibrationSnapshot.ACEPTACION_SIMPLE);
        assertThat(foto.calculo()).isEqualTo(CalibrationSnapshot.GUM_1);
        CalibrationSnapshot.Parameter parametro = foto.parametros().getFirst();
        assertThat(parametro.id()).isEqualTo(plantilla.getParametros().getFirst().id());
        assertThat(parametro.unidad()).isEqualTo("%HR");
        assertThat(parametro.idUnidad()).isEqualTo(UnaPlantilla.UNIDAD);
        assertThat(parametro.pruebas()).extracting(CalibrationSnapshot.Test::forma)
                .containsExactly("EXACTITUD", "POSICIONES", "REPETIBILIDAD");
        CalibrationSnapshot.Test posiciones = parametro.pruebas().get(1);
        assertThat(posiciones.carga()).isEqualByComparingTo("100");
        assertThat(posiciones.puntos()).extracting(CalibrationSnapshot.Point::posicion)
                .containsExactly("Centro", "Borde");
        assertThat(parametro.pruebas().getFirst().puntos().getFirst().emp()).isEqualByComparingTo("0.5");
        assertThat(parametro.pruebas().get(2).repeticiones()).isEqualTo(3);
        assertThat(parametro.resolucionEnCero()).isFalse();
    }

    @Test
    @DisplayName("dos parametros con la misma unidad consultan la unidad una sola vez")
    void unaConsultaPorUnidad() {
        laUnidadEs("°C");

        CalibrationSnapshot foto = fotografiador.of(UnaPlantilla.dosParametros());

        assertThat(foto.parametros()).hasSize(2);
        verify(metrologia, times(1)).findUnitById(any());
    }

    @Test
    @DisplayName("la resolucion del cero de una plantilla se conserva")
    void resolucionEnCero() {
        laUnidadEs("g");

        assertThat(fotografiador.of(UnaPlantilla.conResolucionEnCero()).parametros().getFirst().resolucionEnCero())
                .isTrue();
    }

    @Test
    @DisplayName("un EMP interpolado se congela como interpolado: el informe le pone su daga")
    void elEmpInterpolado() {
        laUnidadEs("°C");
        CalibrationTemplate plantilla = UnaPlantilla.armar("Metodo", new CalibrationTemplate.ParameterDraft(null,
                "Temperatura", UnaPlantilla.UNIDAD, false, java.util.List.of(new CalibrationTemplate.TestDraft(
                        com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.EXACTITUD, null,
                        null, java.util.List.of(
                                new CalibrationTemplate.PointDraft(new java.math.BigDecimal("20"), null,
                                        new java.math.BigDecimal("0.5"), true),
                                new CalibrationTemplate.PointDraft(new java.math.BigDecimal("37"), null,
                                        new java.math.BigDecimal("0.5"), false))))));

        CalibrationSnapshot foto = fotografiador.of(plantilla);

        assertThat(foto.parametros().getFirst().pruebas().getFirst().puntos())
                .extracting(CalibrationSnapshot.Point::empInterpolado).containsExactly(true, false);
    }

    @Test
    @DisplayName("lleva el nombre de la familia de la calibración, que decide el diseño del informe (lote B)")
    void laFamilia() {
        laUnidadEs("kg");

        CalibrationSnapshot balanzas = fotografiador.of(
                UnaPlantilla.enFamilia(UnaPlantilla.conResolucionEnCero(), CalibrationFamily.BALANZAS));
        CalibrationSnapshot termometria = fotografiador.of(
                UnaPlantilla.enFamilia(UnaPlantilla.completa(), CalibrationFamily.TERMOMETRIA));

        assertThat(balanzas.familia()).isEqualTo("BALANZAS");
        assertThat(balanzas.esDeBalanzas()).isTrue();
        assertThat(termometria.familia()).isEqualTo("TERMOMETRIA");
        assertThat(termometria.esDeBalanzas()).isFalse();
    }

    @Test
    @DisplayName("una plantilla sin declarar no tiene familia")
    void sinDeclarar() {
        CalibrationSnapshot foto = fotografiador.of(UnaPlantilla.vacia());

        assertThat(foto.familia()).isNull();
        assertThat(foto.esDeBalanzas()).isFalse();
    }

    @Test
    @DisplayName("una plantilla retirada, aunque conserve sus parámetros, no tiene familia: no está declarada")
    void retirada() {
        laUnidadEs("kg");
        CalibrationTemplate vigente = UnaPlantilla.enFamilia(UnaPlantilla.completa(), CalibrationFamily.BALANZAS);
        CalibrationTemplate retirada = CalibrationTemplate.rehydrate(vigente.getId(), vigente.getNombre(),
                CalibrationFamily.BALANZAS, false, vigente.getMetodo(), vigente.getParametros(), vigente.getTipos());

        assertThat(fotografiador.of(retirada).familia()).isNull();
    }

    @Test
    @DisplayName("una unidad que ya no existe se dice, no se imprime sin simbolo")
    void unidadInexistente() {
        when(metrologia.findUnitById(UnaPlantilla.UNIDAD)).thenThrow(new MeasurementUnitNotFoundException(UnaPlantilla.UNIDAD));

        assertThatThrownBy(() -> fotografiador.of(UnaPlantilla.completa()))
                .isInstanceOf(MeasurementUnitNotFoundException.class);
    }
}
