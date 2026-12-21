package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationStandard;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Un informe cerrado antes de {@code V74} se imprime <b>igual que antes del lote</b> (2026-12-14): el HTML entero
 * de la hoja de un oxímetro con dos lecturas en cada punto —la forma de los 166 reportes reales con
 * {@code cantidadDatos} 2— se compara contra el que producía {@code main} antes de {@code V74}, guardado en
 * {@code report/oximetro-antes-de-v74.html} y generado sobre {@code 004d64aa}. Si cambia una fila, el orden, la
 * «· n», la conformidad o la gráfica, falla.
 *
 * <p>El documento lleva los puntos en el orden en que salían de la base, que no es el de su valor, y una tercera
 * verificación por tomas, que antes de {@code V74} ya se congelaba sin cantidad.
 *
 * <p>El 2026-12-20 el archivo cambió solo en el {@code @page} de la cabeza: el pie de cada página ganó la marca
 * «Powered by MalphasOS», con la versión de las pruebas, 9.8.7, y sus tres cajas de ancho fijo. El cuerpo, que es
 * lo que esta prueba cuida, es byte a byte el de antes. Ese mismo día la cabeza ganó, tras el título, las dos
 * {@code <meta>} de las propiedades del PDF, el autor y el creador. Y en la segunda vuelta de ese día, otra vez
 * solo el {@code @page}: la marca de 20 px y la caja del centro con cuerpo cero, sin {@code vertical-align}; y el
 * comentario de las {@code <meta>}, que ya no dice que las propiedades van a Gotenberg.
 */
class LegacyReportSheetGoldenTest {

    private static final ReportHtmlRenderer RENDERER = new ReportHtmlRenderer(motor(), "https://malphasos.example/",
            new PoweredByMark("9.8.7"));

    private static final UUID SATURACION = UUID.fromString("5a700000-0000-4000-8000-000000000001");
    private static final UUID PULSO = UUID.fromString("5a700000-0000-4000-8000-000000000002");
    private static final UUID TEMPERATURA = UUID.fromString("5a700000-0000-4000-8000-000000000003");
    private static final UUID S85 = UUID.fromString("5a700000-0000-4000-8000-000000000085");
    private static final UUID S95 = UUID.fromString("5a700000-0000-4000-8000-000000000095");
    private static final UUID S98 = UUID.fromString("5a700000-0000-4000-8000-000000000098");
    private static final UUID P40 = UUID.fromString("5a700000-0000-4000-8000-000000000040");
    private static final UUID P80 = UUID.fromString("5a700000-0000-4000-8000-000000000080");
    private static final UUID P140 = UUID.fromString("5a700000-0000-4000-8000-000000000140");

    private static SpringTemplateEngine motor() {
        ClassLoaderTemplateResolver plantillas = new ClassLoaderTemplateResolver();
        plantillas.setPrefix("templates/");
        plantillas.setSuffix(".html");
        plantillas.setTemplateMode(TemplateMode.HTML);
        plantillas.setCharacterEncoding("UTF-8");
        SpringTemplateEngine motor = new SpringTemplateEngine();
        motor.setTemplateResolver(plantillas);

        return motor;
    }

    private static void lectura(UnInforme informe, UUID verificacion, UUID punto, int secuencia, String patron,
            String equipo) {
        informe.lecturas.add(VerificationReading.rehydrate(UUID.randomUUID(), verificacion, punto, secuencia,
                new BigDecimal(patron), new BigDecimal(equipo), true));
    }

    /** El oxímetro como lo congeló un reporte cerrado antes de V74; las lecturas, en cualquier orden. */
    private static UnInforme oximetroDeAntes() {
        UnInforme informe = new UnInforme().cerrado(ServiceResult.OPERATIVO);
        informe.verificaciones.clear();
        informe.verificaciones.add(new ReportDocument.Verificacion(SATURACION, "Saturación", "%SpO2", 2,
                new BigDecimal("2"), List.of(
                        new ReportDocument.Punto(S98, new BigDecimal("98.0000")),
                        new ReportDocument.Punto(S85, new BigDecimal("85.0000")),
                        new ReportDocument.Punto(S95, new BigDecimal("95.0000")))));
        informe.verificaciones.add(new ReportDocument.Verificacion(PULSO, "Frecuencia cardiaca", "lpm", 2,
                new BigDecimal("3"), List.of(
                        new ReportDocument.Punto(P140, new BigDecimal("140.0000")),
                        new ReportDocument.Punto(P40, new BigDecimal("40.0000")),
                        new ReportDocument.Punto(P80, new BigDecimal("80.0000")))));
        informe.verificaciones.add(new ReportDocument.Verificacion(TEMPERATURA, "Temperatura", "°C", null,
                new BigDecimal("0.5"), List.of()));

        lectura(informe, SATURACION, S98, 2, "98", "96");
        lectura(informe, SATURACION, S85, 1, "85", "86");
        lectura(informe, SATURACION, S98, 1, "98", "98");
        lectura(informe, SATURACION, S95, 2, "95", "95");
        lectura(informe, SATURACION, S85, 2, "85", "84");
        lectura(informe, SATURACION, S95, 1, "95", "97.5");
        lectura(informe, PULSO, P80, 1, "80", "81");
        lectura(informe, PULSO, P140, 2, "140", "143");
        lectura(informe, PULSO, P40, 1, "40", "40");
        lectura(informe, PULSO, P80, 2, "80", "79");
        lectura(informe, PULSO, P140, 1, "140", "139");
        lectura(informe, PULSO, P40, 2, "40", "45");
        lectura(informe, TEMPERATURA, null, 2, "36.5", "36.6");
        lectura(informe, TEMPERATURA, null, 1, "36.0", "36.9");
        lectura(informe, TEMPERATURA, null, 3, "37.0", "37.1");
        for (UUID verificacion : List.of(SATURACION, PULSO, TEMPERATURA)) {
            informe.patrones.add(new VerificationStandard(UUID.randomUUID(), verificacion, UnInforme.PATRON.id(), true));
        }

        return informe;
    }

    private static String hoja() {
        return RENDERER.render(ReportSheetComposer.compose(oximetroDeAntes().vista()));
    }

    @Test
    @DisplayName("un oxímetro cerrado antes de V74, con dos lecturas por punto, da el mismo HTML que antes del lote")
    void mismoHtmlQueAntes() throws IOException {
        String esperado;
        try (InputStream entrada = getClass().getResourceAsStream("/report/oximetro-antes-de-v74.html")) {
            assertThat(entrada).describedAs("la hoja guardada de antes de V74").isNotNull();
            esperado = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(hoja()).isEqualTo(esperado);
    }

    @Test
    @DisplayName("la hoja es la misma dos veces: nada aleatorio ni de la fecha de hoy entra en ella")
    void determinista() {
        assertThat(hoja()).isEqualTo(hoja());
    }
}
