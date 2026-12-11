package com.malphasos.malphasos.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.calibration.UnaFotografia;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * La empresa congelada en el documento de un informe y su aclaración del informe de calibración (V73,
 * 2026-12-11): las dos copias que hacen el cierre de una calibración y la carga de datos la conservan, y un
 * documento congelado antes de V73, que no trae la clave, la lee nula.
 */
class ReportDocumentCompanyTest {

    private static final ReportDocument.Empresa EMPRESA = new ReportDocument.Empresa("Ejemplo S.A.S.", "900",
            "Carrera 1", "Ciudad", "300", "La garantía", "La del técnico", "FT-2", "a".repeat(64),
            "La de la calibración");

    private static ReportDocument conPlantilla() {
        ReportDocument base = UnDocumento.CUALQUIERA;
        return new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                base.verificaciones(), EMPRESA, "Ingeniero", "huella", base.pasos(), base.patrones(),
                UnaFotografia.de(UnaPlantilla.completa()));
    }

    @Test
    @DisplayName("un documento congelado antes de V73, sin la clave, lee nula la aclaración del informe de calibración")
    void unDocumentoSinLaClave() {
        // El mismo lector que la persistencia: JSON.readValue en ServiceReportPersistenceMapper.
        JsonMapper json = JsonMapper.builder().build();
        ObjectNode escrito = json.valueToTree(EMPRESA);
        escrito.remove("aclaracionCalibracion");

        ReportDocument.Empresa leida = json.treeToValue(escrito, ReportDocument.Empresa.class);

        assertThat(leida.aclaracionCalibracion()).isNull();
        // La del informe técnico no se cuela en su lugar: es justo el texto que no vale en una calibración.
        assertThat(leida.aclaracion()).isEqualTo("La del técnico");
        assertThat(leida).usingRecursiveComparison().ignoringFields("aclaracionCalibracion").isEqualTo(EMPRESA);
    }

    @Test
    @DisplayName("congelar los resultados de una calibración conserva la aclaración del informe de calibración")
    void alCerrarUnaCalibracion() {
        ReportDocument documento = conPlantilla();
        CalibrationSnapshot plantilla = documento.calibracion();
        CalibrationResults resultados = CalibrationResults.of(CalibrationEvaluator.evaluate(plantilla,
                CalibrationRecord.empty(), Map.of(), LocalDate.of(2026, 12, 11), ServiceResult.FUERA_DE_SERVICIO));

        ReportDocument congelado = documento.conResultadosCalibracion(resultados);

        assertThat(congelado.empresa()).isEqualTo(EMPRESA);
        assertThat(congelado.empresa().aclaracionCalibracion()).isEqualTo("La de la calibración");
    }

    @Test
    @DisplayName("cambiar los patrones conserva la aclaración del informe de calibración")
    void otrosPatrones() {
        assertThat(conPlantilla().conPatrones(List.of()).empresa()).isEqualTo(EMPRESA);
    }
}
