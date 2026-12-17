package com.malphasos.malphasos.report.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.model.ReportCatalog;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El catálogo de un reporte dice si es de calibración, y la pantalla decide con eso si enseña la captura de la
 * calibración o el formulario del informe técnico (ronda completa antes de la versión, 2026-12-16).
 */
@DisplayName("ReportCatalog: si el reporte es de calibracion")
class ReportCatalogTest {

    private static final CalibrationSnapshot PLANTILLA = new CalibrationSnapshot("Metodo", List.of());

    @Test
    @DisplayName("un cerrado con la plantilla congelada es de calibracion y lleva esa plantilla")
    void unCerradoDeCalibracion() {
        ReportDocument documento = UnDocumento.CUALQUIERA;
        ReportDocument conPlantilla = new ReportDocument(documento.version(), documento.orden(), documento.cliente(),
                documento.equipo(), documento.verificaciones(), documento.empresa(), documento.ingeniero(),
                documento.huellaFirmaIngeniero(), documento.pasos(), documento.patrones(), PLANTILLA);

        ReportCatalog catalogo = ReportCatalog.of(conPlantilla);

        assertThat(catalogo.deCalibracion()).isTrue();
        assertThat(catalogo.calibracion()).isSameAs(PLANTILLA);
    }

    @Test
    @DisplayName("un cerrado sin plantilla congelada no es de calibracion")
    void unCerradoTecnico() {
        ReportCatalog catalogo = ReportCatalog.of(UnDocumento.CUALQUIERA);

        assertThat(catalogo.deCalibracion()).isFalse();
        assertThat(catalogo.calibracion()).isNull();
    }

    @Test
    @DisplayName("un catalogo con la plantilla no puede decir que no es de calibracion")
    void plantillaSinCalibracion() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ReportCatalog(List.of(), List.of(), List.of(), false, PLANTILLA));
    }
}
