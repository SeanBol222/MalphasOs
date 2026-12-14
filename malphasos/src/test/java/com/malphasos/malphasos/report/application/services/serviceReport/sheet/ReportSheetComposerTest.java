package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.ReportSheet;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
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

    // ------------------------------------------------ el orden de las filas (V74, 2026-12-14)

    private static final UUID P80 = UUID.fromString("0e0e0e0e-0000-4000-8000-000000000080");
    private static final UUID P40 = UUID.fromString("0e0e0e0e-0000-4000-8000-000000000040");
    private static final UUID OTRO80 = UUID.fromString("0e0e0e0e-0000-4000-8000-000000000081");
    private static final UUID P140 = UUID.fromString("0e0e0e0e-0000-4000-8000-000000000140");

    /** Un informe con la verificación de pulso: sus puntos 80, 40, 80 y 140 lpm, y la cantidad dada. */
    private static UnInforme pulso(Integer cantidadDatos) {
        UnInforme informe = new UnInforme().cerrado(ServiceResult.OPERATIVO);
        informe.verificaciones.set(0, new ReportDocument.Verificacion(UnInforme.VERIFICACION, "Pulso", "lpm",
                cantidadDatos, null, List.of(
                        new ReportDocument.Punto(P80, new BigDecimal("80")),
                        new ReportDocument.Punto(P40, new BigDecimal("40")),
                        new ReportDocument.Punto(OTRO80, new BigDecimal("80")),
                        new ReportDocument.Punto(P140, new BigDecimal("140")))));
        return informe;
    }

    private static void lectura(UnInforme informe, UUID punto, int secuencia, String equipo) {
        informe.lecturas.add(VerificationReading.rehydrate(UUID.randomUUID(), UnInforme.VERIFICACION, punto, secuencia,
                new BigDecimal(equipo), new BigDecimal(equipo), true));
    }

    private static List<String> registros(UnInforme informe) {
        return ReportSheetComposer.compose(informe.vista()).medidas().getFirst().filas().stream()
                .map(ReportSheet.Fila::registro).toList();
    }

    private static List<String> lecturasDelEquipo(UnInforme informe) {
        return ReportSheetComposer.compose(informe.vista()).medidas().getFirst().filas().stream()
                .map(ReportSheet.Fila::equipo).toList();
    }

    @Test
    @DisplayName("un documento nuevo imprime las filas en el orden de sus puntos, no por valor (V74)")
    void documentoNuevoEnElOrdenDeclarado() {
        // Sin cantidadDatos: es un documento congelado desde V74. Las lecturas llegan en cualquier orden.
        UnInforme informe = pulso(null);
        lectura(informe, P140, 1, "141");
        lectura(informe, OTRO80, 1, "82");
        lectura(informe, P40, 1, "40");
        lectura(informe, P80, 1, "81");

        assertThat(registros(informe)).containsExactly("80 lpm", "40 lpm", "80 lpm", "140 lpm");
        // Los dos 80 no se confunden: cada fila lleva la lectura de su punto.
        assertThat(lecturasDelEquipo(informe)).containsExactly("81", "40", "82", "141");
    }

    @Test
    @DisplayName("un documento de antes de V74 con dos lecturas por punto se imprime como se firmo")
    void documentoDeAntesComoSeFirmo() {
        // cantidadDatos 2: por el valor del punto y, dentro de el, por secuencia, con la «· n». Es lo que
        // imprimia la hoja antes de V74, y el PDF de un reporte cerrado no puede cambiar.
        UnInforme informe = pulso(2);
        lectura(informe, P80, 2, "79");
        lectura(informe, P140, 1, "141");
        lectura(informe, P40, 2, "41");
        lectura(informe, P40, 1, "40");
        lectura(informe, P80, 1, "81");

        assertThat(registros(informe)).containsExactly(
                "40 lpm · 1", "40 lpm · 2", "80 lpm · 1", "80 lpm · 2", "140 lpm · 1");
        assertThat(lecturasDelEquipo(informe)).containsExactly("40", "41", "81", "79", "141");
    }

    @Test
    @DisplayName("un documento de antes de V74 con una lectura por punto sigue por valor y sin numero")
    void documentoDeAntesConUnaLectura() {
        UnInforme informe = pulso(1);
        lectura(informe, P140, 1, "141");
        lectura(informe, P80, 1, "81");
        lectura(informe, P40, 1, "40");

        assertThat(registros(informe)).containsExactly("40 lpm", "80 lpm", "140 lpm");
    }
}
