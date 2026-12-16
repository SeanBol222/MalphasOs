package com.malphasos.malphasos.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * La familia de la calibración congelada en el documento de un informe (lote B, 2026-12-15): una clave anulable de
 * {@code calibracion}, sin subir la versión del documento, como la aclaración de V73. Se lee y se escribe con el
 * mismo lector que la persistencia —{@code JSON.readValue} en {@code ServiceReportPersistenceMapper}—.
 */
class CalibrationSnapshotFamilyTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static CalibrationSnapshot plantilla(String familia) {
        CalibrationSnapshot.Point punto = new CalibrationSnapshot.Point(UUID.randomUUID(), 1, new BigDecimal("40"),
                null, BigDecimal.ONE, false);
        CalibrationSnapshot.Test exactitud = new CalibrationSnapshot.Test(UUID.randomUUID(),
                CalibrationSnapshot.Test.EXACTITUD, 1, null, List.of(punto));

        return new CalibrationSnapshot("Método", List.of(new CalibrationSnapshot.Parameter(UUID.randomUUID(), "Masa",
                UUID.randomUUID(), "kg", true, List.of(exactitud))), CalibrationSnapshot.ACEPTACION_SIMPLE,
                CalibrationSnapshot.GUM_1, familia);
    }

    private static ReportDocument documento(CalibrationSnapshot calibracion) {
        ReportDocument base = UnDocumento.CUALQUIERA;

        return new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                base.patrones(), calibracion);
    }

    @Test
    @DisplayName("se escribe con su nombre y se lee igual, y el documento sigue en la versión 4")
    void idaYVuelta() {
        ReportDocument escrito = documento(plantilla(CalibrationSnapshot.BALANZAS));

        JsonNode arbol = JSON.valueToTree(escrito);
        ReportDocument leido = JSON.treeToValue(arbol, ReportDocument.class);

        assertThat(arbol.get("version").asInt()).isEqualTo(4);
        assertThat(arbol.get("calibracion").get("familia").asString()).isEqualTo("BALANZAS");
        assertThat(leido.calibracion().familia()).isEqualTo("BALANZAS");
        assertThat(leido.calibracion().esDeBalanzas()).isTrue();
        assertThat(leido).isEqualTo(escrito);
    }

    @Test
    @DisplayName("esDeBalanzas no se escribe: el documento lleva la familia y nada derivado de ella")
    void loDerivadoNoSeEscribe() {
        JsonNode calibracion = JSON.valueToTree(plantilla(CalibrationSnapshot.BALANZAS));

        assertThat(calibracion.propertyNames()).containsExactlyInAnyOrder(
                "metodo", "parametros", "reglaDecision", "calculo", "familia");
    }

    @Test
    @DisplayName("un documento congelado antes del lote B, sin la clave, lee nula la familia y no es de balanzas")
    void sinLaClave() {
        ObjectNode arbol = JSON.valueToTree(documento(plantilla(CalibrationSnapshot.BALANZAS)));
        ((ObjectNode) arbol.get("calibracion")).remove("familia");

        ReportDocument leido = JSON.treeToValue(arbol, ReportDocument.class);

        assertThat(leido.calibracion().familia()).isNull();
        assertThat(leido.calibracion().esDeBalanzas()).isFalse();
        assertThat(leido.calibracion().parametros()).hasSize(1);
        // Vuelto a escribir, la clave sale nula: no se inventa una familia que el cierre no congeló.
        assertThat(JSON.valueToTree(leido).get("calibracion").get("familia").isNull()).isTrue();
    }

    @Test
    @DisplayName("una familia que el código ya no conoce se lee tal cual y no es de balanzas")
    void unaFamiliaDesconocida() {
        ObjectNode arbol = JSON.valueToTree(documento(plantilla(CalibrationSnapshot.BALANZAS)));
        ((ObjectNode) arbol.get("calibracion")).put("familia", "MICROPIPETAS");

        ReportDocument leido = JSON.treeToValue(arbol, ReportDocument.class);

        assertThat(leido.calibracion().familia()).isEqualTo("MICROPIPETAS");
        assertThat(leido.calibracion().esDeBalanzas()).isFalse();
        assertThat(JSON.valueToTree(leido).get("calibracion").get("familia").asString()).isEqualTo("MICROPIPETAS");
    }

    @Test
    @DisplayName("el constructor sin familia, el de los documentos de antes, la deja nula")
    void elConstructorDeAntes() {
        CalibrationSnapshot antes = new CalibrationSnapshot("Método", List.of(), CalibrationSnapshot.ACEPTACION_SIMPLE,
                CalibrationSnapshot.GUM_1);

        assertThat(antes.familia()).isNull();
        assertThat(new CalibrationSnapshot("Método", List.of()).familia()).isNull();
    }
}
