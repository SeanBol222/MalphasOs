package com.malphasos.malphasos.dataload.infrastructure.output.writer;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.dataload.application.model.LoadDocument;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.calibration.UnaFotografia;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.UsedReferenceStandard;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Qué certificado de un patrón lleva el informe de un día: el catálogo solo guarda el último. */
class HistoryWriterTest {

    private static final UUID PATRON = UUID.randomUUID();
    private static final UsedReferenceStandard HOY = new UsedReferenceStandard(PATRON, "Manómetro", "Fluke", "MD-1",
            "C-2025", LocalDate.of(2026, 1, 1), "700G", "PAT-1", "0 a 300", "0,1", LocalDate.of(2025, 1, 1), "Lab");

    private static LoadRefs conCertificados(LoadDocument.Certificate... certificados) {
        LoadRefs refs = new LoadRefs();
        refs.putStandard("pat", new LoadRefs.StandardRef(PATRON, List.of(certificados)));
        return refs;
    }

    private static LoadDocument.Certificate cert(String numero, String calibracion, String vencimiento) {
        return new LoadDocument.Certificate(numero, LocalDate.parse(calibracion), LocalDate.parse(vencimiento), "Lab " + numero);
    }

    @Test
    @DisplayName("el vigente ese dia, y entre dos vigentes el calibrado mas tarde")
    void elVigente() {
        LoadRefs refs = conCertificados(cert("C-2023", "2023-01-01", "2024-03-01"), cert("C-2024", "2024-01-15", "2025-01-15"),
                cert("C-2025", "2025-01-01", "2026-01-01"));

        UsedReferenceStandard ficha = HistoryWriter.vigenteEl(LocalDate.of(2024, 2, 1), HOY, refs);

        assertThat(ficha.certificado()).isEqualTo("C-2024");
        assertThat(ficha.vencimiento()).isEqualTo(LocalDate.of(2025, 1, 15));
        assertThat(ficha.fechaCalibracion()).isEqualTo(LocalDate.of(2024, 1, 15));
        assertThat(ficha.empresaCalibradora()).isEqualTo("Lab C-2024");
        assertThat(ficha.serie()).describedAs("lo demás es la ficha de hoy").isEqualTo("MD-1");
    }

    @Test
    @DisplayName("el vigente aunque despues se calibrara otro que vencio antes")
    void elVigenteNoElUltimoCalibrado() {
        LoadRefs refs = conCertificados(cert("LARGO", "2023-01-01", "2025-01-01"), cert("CORTO", "2024-01-01", "2024-01-31"));

        assertThat(HistoryWriter.vigenteEl(LocalDate.of(2024, 6, 1), HOY, refs).certificado()).isEqualTo("LARGO");
    }

    @Test
    @DisplayName("si ninguno estaba vigente, el ultimo calibrado antes: el informe dice lo que hubo")
    void ningunoVigente() {
        LoadRefs refs = conCertificados(cert("C-2022", "2022-01-01", "2023-01-01"), cert("C-2023", "2023-01-01", "2024-01-01"),
                cert("C-2025", "2025-01-01", "2026-01-01"));

        assertThat(HistoryWriter.vigenteEl(LocalDate.of(2024, 6, 1), HOY, refs).certificado()).isEqualTo("C-2023");
    }

    @Test
    @DisplayName("un servicio anterior a toda calibracion lleva el primer certificado")
    void antesDeTodos() {
        LoadRefs refs = conCertificados(cert("C-2025", "2025-01-01", "2026-01-01"), cert("C-2024", "2024-01-01", "2025-01-01"));

        assertThat(HistoryWriter.vigenteEl(LocalDate.of(2023, 6, 1), HOY, refs).certificado()).isEqualTo("C-2024");
    }

    @Test
    @DisplayName("el numero elegido no lo tiene nadie: ni la base ni otro de la misma carga")
    void unNumeroLibre() {
        UUID deLaCarga = UUID.fromString("aaaaaa00-0000-0000-0000-000000000001");
        UUID deLaBase = UUID.fromString("bbbbbb00-0000-0000-0000-000000000002");
        UUID libre = UUID.fromString("cccccc00-0000-0000-0000-000000000003");
        Iterator<UUID> salen = List.of(deLaCarga, deLaBase, libre).iterator();
        Set<String> enLaCarga = new HashSet<>(Set.of("AAAAAA"));

        UUID id = HistoryWriter.libre("BBBBBB"::equals, enLaCarga, salen::next);

        assertThat(id).isEqualTo(libre);
        assertThat(enLaCarga).describedAs("y queda tomado para el siguiente").contains("CCCCCC");
    }

    @Test
    @DisplayName("el documento de un reporte cargado cambia solo los certificados de sus patrones: conserva la"
            + " plantilla y los resultados de una calibracion y el rango del equipo (2026-12-11)")
    void elDocumentoConservaLoQueNoCambia() {
        // El formato de carga no trae calibraciones —ni lecturas de calibracion ni su seccion—, de modo que hoy el
        // compositor nunca le da plantilla a un reporte cargado. Pero el documento se sella con la version de hoy, y
        // lo que esta escritura no quiere cambiar tiene que salir como entro, lo traiga o no el formato.
        LoadRefs refs = conCertificados(cert("C-2024", "2024-01-15", "2025-01-15"),
                cert("C-2025", "2025-01-01", "2026-01-01"));
        LocalDate dia = LocalDate.of(2024, 6, 1);
        CalibrationSnapshot plantilla = UnaFotografia.de(UnaPlantilla.completa());
        CalibrationResults resultados = CalibrationResults.of(CalibrationEvaluator.evaluate(plantilla,
                CalibrationRecord.empty(), Map.of(), dia, ServiceResult.FUERA_DE_SERVICIO));
        ReportDocument.Equipo e = UnDocumento.CUALQUIERA.equipo();
        ReportDocument base = UnDocumento.CUALQUIERA;
        ReportDocument hoy = new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(),
                new ReportDocument.Equipo(e.tipo(), e.marca(), e.modelo(), e.serie(), e.numeroHojaVida(),
                        e.numeroInventario(), e.codigoInterno(), e.tecnologia(), e.uso(), e.riesgo(), e.alimentacion(),
                        e.voltaje(), e.potencia(), e.amperaje(), e.frecuencia(), "0 a 200 kg"),
                base.verificaciones(), base.empresa(), "Ingeniero", "huella", base.pasos(),
                List.of(new ReportDocument.Patron(UUID.randomUUID(), HOY)), plantilla, resultados);

        ReportDocument cargado = HistoryWriter.conCertificadosDelDia(hoy, dia, refs);

        assertThat(cargado.patrones()).singleElement()
                .satisfies(p -> assertThat(p.ficha().certificado()).isEqualTo("C-2024"));
        assertThat(cargado.calibracion()).isEqualTo(plantilla);
        assertThat(cargado.resultadosCalibracion()).isEqualTo(resultados);
        assertThat(cargado.equipo().rango()).isEqualTo("0 a 200 kg");
        assertThat(cargado).describedAs("todo lo demas, componente a componente")
                .usingRecursiveComparison().ignoringFields("patrones").isEqualTo(hoy);
    }

    /**
     * La carga sella el documento con la versión de hoy, y la versión 4 lleva desde V73 la aclaración del informe de
     * calibración de la empresa: un documento cargado tiene que salir con ella, no con la empresa de nueve componentes
     * de las versiones 1 a 3.
     */
    @Test
    @DisplayName("el documento de un reporte cargado conserva la aclaracion del informe de calibracion de la empresa"
            + " (V73)")
    void elDocumentoConservaLaAclaracionDeCalibracion() {
        LoadRefs refs = conCertificados(cert("C-2024", "2024-01-15", "2025-01-15"));
        ReportDocument base = UnDocumento.CUALQUIERA;
        ReportDocument.Empresa empresa = new ReportDocument.Empresa("Ejemplo S.A.S.", "900", "Carrera 1", "Ciudad",
                "300", "La garantia", "La del tecnico", "FT-2", "a".repeat(64), "La de la calibracion");
        ReportDocument hoy = new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                base.verificaciones(), empresa, "Ingeniero", "huella", base.pasos(),
                List.of(new ReportDocument.Patron(UUID.randomUUID(), HOY)));

        ReportDocument cargado = HistoryWriter.conCertificadosDelDia(hoy, LocalDate.of(2024, 6, 1), refs);

        assertThat(cargado.empresa()).isEqualTo(empresa);
        assertThat(cargado.empresa().aclaracionCalibracion()).isEqualTo("La de la calibracion");
    }

    @Test
    @DisplayName("un patron que no es de la carga se queda con la ficha de hoy")
    void unoQueNoEsDeLaCarga() {
        assertThat(HistoryWriter.vigenteEl(LocalDate.of(2024, 6, 1), HOY, new LoadRefs())).isSameAs(HOY);
    }
}
