package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Lo que el compositor deriva en vez de guardar (2026-10-17). Lo que imprime lo fija
 * {@code ReportHtmlRendererTest}; aquí, los bordes del próximo servicio, que son los de
 * {@code documento-reporte.spec.ts}.
 */
class ReportSheetComposerTest {

    @Test
    @DisplayName("el próximo servicio suma la periodicidad en meses de calendario")
    void sumaLaPeriodicidad() {
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 1, 7), "SEMESTRAL"))
                .isEqualTo(LocalDate.of(2026, 7, 7));
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 10, 15), "TRIMESTRAL"))
                .isEqualTo(LocalDate.of(2027, 1, 15));
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 12, 31), "MENSUAL"))
                .isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 3, 1), "ANUAL"))
                .isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    @DisplayName("se recorta al fin de mes: el 31 de agosto más seis meses es el último día de febrero")
    void finDeMes() {
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 8, 31), "SEMESTRAL"))
                .isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2028, 2, 29), "ANUAL"))
                .isEqualTo(LocalDate.of(2029, 2, 28));
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2027, 8, 31), "SEMESTRAL"))
                .isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    @DisplayName("sin fecha o sin periodicidad no hay próximo servicio")
    void sinDatos() {
        assertThat(ReportSheetComposer.proximoServicio(null, "ANUAL")).isNull();
        assertThat(ReportSheetComposer.proximoServicio(LocalDate.of(2026, 1, 7), null)).isNull();
    }

    @Test
    @DisplayName("un informe cerrado con diez correos congelados imprime los dos primeros (V72)")
    void dosCorreosDeLosCongelados() {
        UnInforme informe = new UnInforme().cerrado(ServiceResult.OPERATIVO);
        informe.correos = IntStream.rangeClosed(1, 10).mapToObj(i -> "correo" + i + "@hospital.co").toList();

        assertThat(ReportSheetComposer.compose(informe.vista()).cliente().correo())
                .isEqualTo("correo1@hospital.co · correo2@hospital.co");
    }

    @Test
    @DisplayName("con uno o ninguno, imprime lo que hay (V72)")
    void menosDeDosCorreos() {
        UnInforme uno = new UnInforme();
        uno.correos = List.of("solo@hospital.co");
        UnInforme ninguno = new UnInforme();
        ninguno.correos = List.of();

        assertThat(ReportSheetComposer.compose(uno.vista()).cliente().correo()).isEqualTo("solo@hospital.co");
        assertThat(ReportSheetComposer.compose(ninguno.vista()).cliente().correo()).isEqualTo(SheetFormat.SIN_DATO);
    }
}
