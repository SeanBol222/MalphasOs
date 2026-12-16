package com.malphasos.malphasos.report.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.report.application.calibration.UnaFotografia;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.application.model.ReportCatalog;
import com.malphasos.malphasos.report.application.ports.input.CalibrationReportServicePort;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import static org.mockito.Mockito.lenient;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;

/** Contrato HTTP de la calibración de un reporte de servicio (lote 2, 2026-12-10). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CalibrationReportRestAdapterTest {

    private static final UUID REPORTE = UUID.randomUUID();
    private static final UUID PARAMETRO = UUID.randomUUID();
    private static final UUID PUNTO = UUID.randomUUID();
    private static final UUID PATRON = UUID.randomUUID();

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationReportServicePort calibrationReportServicePort;
    @MockitoBean private ServiceReportServicePort serviceReportServicePort;
    @MockitoBean private ReadScopeResolver readScopeResolver;

    /** El alcance que el resolutor devuelve: uno que ninguna otra parte del codigo fabricaria. */
    private static final ReadScope ALCANCE = ReadScope.ofClients(Set.of(UUID.randomUUID()));

    @BeforeEach
    void elResolutorDelAlcance() {
        lenient().when(readScopeResolver.scopeFor(any())).thenReturn(ALCANCE);
    }

    /** Una vista con un parametro completo y un patron, calculada de verdad. */
    private static CalibrationView unaVista() {
        CalibrationTemplate plantilla = UnaPlantilla.soloExactitud();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        UUID parametro = plantilla.getParametros().getFirst().id();
        UUID punto = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
        CalibrationStandardCopy copia = new CalibrationStandardCopy(PATRON, UnaPlantilla.UNIDAD, true, LocalDate.of(2026, 12, 1),
                "Manometro patron", "Fluke", "S-1", "CAL-9", LocalDate.of(2099, 1, 1), null, null, null, null, null,
                null, new BigDecimal("0.3"), new BigDecimal("2"));
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(new BigDecimal("20"), new BigDecimal("21"), new BigDecimal("55"),
                        new BigDecimal("56"), new BigDecimal("1013")),
                List.of(new ParameterRecord(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(copia),
                        List.of(new PointRecord(punto, null, List.of(new PointReading(1, new BigDecimal("100.4"))))))));

        return new CalibrationView(REPORTE, ReportState.BORRADOR, false, foto.metodo(), foto.reglaDecision(),
                foto.calculo(), CalibrationEvaluator.evaluate(foto, registro,
                        Map.of(parametro, new BigDecimal("0.05")), LocalDate.of(2026, 12, 10)));
    }

    /** Una vista de un solo punto de exactitud, nominal 100, con la resolucion, la U del patron y la lectura dadas. */
    private static CalibrationView unaVistaCon(String resolucion, String uPatron, String lectura) {
        CalibrationTemplate plantilla = UnaPlantilla.soloExactitud();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        UUID parametro = plantilla.getParametros().getFirst().id();
        UUID punto = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
        CalibrationStandardCopy copia = new CalibrationStandardCopy(PATRON, UnaPlantilla.UNIDAD, true, LocalDate.of(2026, 12, 1),
                "Manometro patron", "Fluke", "S-1", "CAL-9", LocalDate.of(2099, 1, 1), null, null, null, null, null,
                null, new BigDecimal(uPatron), new BigDecimal("2"));
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(new BigDecimal("20"), new BigDecimal("21"), new BigDecimal("55"),
                        new BigDecimal("56"), new BigDecimal("1013")),
                List.of(new ParameterRecord(parametro, UnaPlantilla.UNIDAD, new BigDecimal(resolucion), List.of(copia),
                        List.of(new PointRecord(punto, null, List.of(new PointReading(1, new BigDecimal(lectura))))))));

        return new CalibrationView(REPORTE, ReportState.BORRADOR, false, foto.metodo(), foto.reglaDecision(),
                foto.calculo(), CalibrationEvaluator.evaluate(foto, registro, Map.of(), LocalDate.of(2026, 12, 10)));
    }

    @Nested
    @DisplayName("Leer")
    class Leer {

        @Test
        @DisplayName("GET devuelve la plantilla, lo registrado y lo calculado, con el alcance de quien llama")
        void devuelveLaCalibracion() throws Exception {
            CalibrationView vista = unaVista();
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(vista);

            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.idReporte").value(REPORTE.toString()))
                    .andExpect(jsonPath("$.estado").value("BORRADOR"))
                    .andExpect(jsonPath("$.congelado").value(false))
                    .andExpect(jsonPath("$.reglaDecision").value("ACEPTACION_SIMPLE"))
                    .andExpect(jsonPath("$.calculo").value("GUM-1"))
                    .andExpect(jsonPath("$.metodo").value("Metodo"))
                    .andExpect(jsonPath("$.condiciones.temperaturaInicial").value(20.0))
                    .andExpect(jsonPath("$.condiciones.presion").value(1013.0))
                    .andExpect(jsonPath("$.completo").value(true))
                    .andExpect(jsonPath("$.faltantes").isEmpty())
                    .andExpect(jsonPath("$.avance.puntosCompletos").value(1))
                    .andExpect(jsonPath("$.avance.puntosTotales").value(1))
                    .andExpect(jsonPath("$.obsoletos").value(0))
                    .andExpect(jsonPath("$.hayNoConforme").value(false))
                    .andExpect(jsonPath("$.parametros[0].nombre").value("Presion"))
                    .andExpect(jsonPath("$.parametros[0].unidad").value("°C"))
                    .andExpect(jsonPath("$.parametros[0].resolucion").value(0.1))
                    .andExpect(jsonPath("$.parametros[0].resolucionAnterior").value(0.05))
                    .andExpect(jsonPath("$.parametros[0].patrones[0].desdeOrden").value(true))
                    .andExpect(jsonPath("$.parametros[0].patrones[0].incertidumbre").value(0.3))
                    .andExpect(jsonPath("$.parametros[0].patrones[0].factorCobertura").value(2))
                    .andExpect(jsonPath("$.parametros[0].patrones[0].vigente").value(true))
                    // «otraUnidad» y no «obsoleto», que es el del parametro y habla de sus lecturas.
                    .andExpect(jsonPath("$.parametros[0].patrones[0].otraUnidad").value(false))
                    .andExpect(jsonPath("$.parametros[0].patrones[0].obsoleto").doesNotExist())
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].forma").value("EXACTITUD"))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].emp").value(1))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].completo").value(true))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].referencia").value(100))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].resultado.conforme").value(true))
                    // Lo impreso viaja como texto, con sus ceros: 100.40 y no 100.4 (2026-12-11).
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].resultado.impreso.uExpandida").value("0.31"))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].resultado.impreso.media").value("100.40"))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].resultado.impreso.error").value("0.40"))
                    // Lo sin redondear sigue siendo un numero.
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].resultado.media").value(100.4));

            // El alcance que llega al servicio es el que decide el resolutor para quien llama, no uno libre: con
            // unrestricted() todo lo de arriba pasaria igual y el filtro por dueno no existiria.
            ArgumentCaptor<ReadScope> alcance = ArgumentCaptor.forClass(ReadScope.class);
            verify(calibrationReportServicePort).view(eq(REPORTE), alcance.capture());
            assertThat(alcance.getValue()).isSameAs(ALCANCE);
            assertThat(alcance.getValue()).isNotEqualTo(ReadScope.unrestricted());
        }

        @Test
        @DisplayName("una U por debajo de una millonesima viaja como 0.00000058 y un error cero como 0.00000000, sin"
                + " exponente: el texto es el toPlainString() del valor impreso (2026-12-11)")
        void loImpresoNuncaLlevaExponente() throws Exception {
            // Resolucion de una millonesima —la menor que el parametro guarda— y un patron con U = 0: U = 2 · d/(2√3)
            // = 5,77·10⁻⁷, que a dos cifras hacia arriba es 5,8·10⁻⁷. toString() la escribiria 5.8E-7, y el error cero
            // a ocho decimales, 0E-8.
            CalibrationView vista = unaVistaCon("0.000001", "0", "100");
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(vista);

            String impreso = "$.parametros[0].pruebas[0].puntos[0].resultado.impreso.";
            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(impreso + "uExpandida").value("0.00000058"))
                    .andExpect(jsonPath(impreso + "media").value("100.00000000"))
                    .andExpect(jsonPath(impreso + "error").value("0.00000000"))
                    // Una sola lectura: no hay desviacion que imprimir.
                    .andExpect(jsonPath(impreso + "desviacion").doesNotExist());
        }

        @Test
        @DisplayName("un error de -0,004 con U = 0,31 viaja como 0.00, sin signo: el texto no inventa un cero negativo"
                + " (2026-12-11)")
        void elErrorCeroNoLlevaSigno() throws Exception {
            CalibrationView vista = unaVistaCon("0.1", "0.3", "99.996");
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(vista);

            String resultado = "$.parametros[0].pruebas[0].puntos[0].resultado.";
            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(resultado + "impreso.uExpandida").value("0.31"))
                    .andExpect(jsonPath(resultado + "impreso.media").value("100.00"))
                    .andExpect(jsonPath(resultado + "impreso.error").value("0.00"))
                    // Lo sin redondear si es negativo: el signo se pierde solo al imprimir, porque redondea a cero.
                    .andExpect(jsonPath(resultado + "error").value(-0.004));
        }

        @Test
        @DisplayName("un punto libre trae la lectura del patron y la referencia, que es ella; sin ella, sin referencia"
                + " y sin completar (V71)")
        void puntoLibre() throws Exception {
            CalibrationTemplate plantilla = UnaPlantilla.conPuntosLibres();
            CalibrationSnapshot foto = UnaFotografia.de(plantilla);
            UUID parametro = plantilla.getParametros().getFirst().id();
            UUID x1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
            UUID r1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id();
            CalibrationRecord registro = new CalibrationRecord(AmbientConditions.empty(), List.of(new ParameterRecord(
                    parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(), List.of(
                            new PointRecord(x1, new BigDecimal("19.4"), List.of(new PointReading(1, new BigDecimal("20.4")))),
                            new PointRecord(r1, null, List.of(new PointReading(1, new BigDecimal("20.4"))))))));
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(new CalibrationView(
                    REPORTE, ReportState.BORRADOR, false, foto.metodo(), foto.reglaDecision(), foto.calculo(),
                    CalibrationEvaluator.evaluate(foto, registro, Map.of(), LocalDate.of(2026, 12, 10))));

            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].valor").value(
                            org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].lecturaPatron").value(19.4))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].referencia").value(19.4))
                    .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].completo").value(true))
                    .andExpect(jsonPath("$.parametros[0].pruebas[1].puntos[0].referencia").value(
                            org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.parametros[0].pruebas[1].puntos[0].lecturaPatron").value(
                            org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.parametros[0].pruebas[1].puntos[0].completo").value(false))
                    .andExpect(jsonPath("$.faltantes[?(@ == '«Temperatura»: falta la lectura del patrón en 1 punto"
                            + " libre')]").exists());
        }

        @Test
        @DisplayName("cada punto trae lecturasPatron, siempre, y lo impreso trae mediaPatron: la de las tomas en un punto"
                + " libre de repetibilidad, nula en los demas (2026-12-15)")
        void patronEnCadaToma() throws Exception {
            CalibrationTemplate plantilla = UnaPlantilla.conPuntosLibres();
            CalibrationSnapshot foto = UnaFotografia.de(plantilla);
            UUID parametro = plantilla.getParametros().getFirst().id();
            UUID x1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
            UUID nominal = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 1).id();
            UUID r1 = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id();
            CalibrationStandardCopy copia = new CalibrationStandardCopy(PATRON, UnaPlantilla.UNIDAD, false,
                    LocalDate.of(2026, 12, 1), "Termohigrometro patron", null, "S-1", "CAL-9", LocalDate.of(2099, 1, 1),
                    null, null, null, null, null, null, new BigDecimal("0.3"), new BigDecimal("2"));
            CalibrationRecord registro = new CalibrationRecord(AmbientConditions.empty(), List.of(new ParameterRecord(
                    parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(copia), List.of(
                            new PointRecord(x1, new BigDecimal("19.4"), List.of(new PointReading(1, new BigDecimal("20.4")))),
                            new PointRecord(nominal, null, List.of(new PointReading(1, new BigDecimal("37.1")))),
                            new PointRecord(r1, null,
                                    List.of(new PointReading(1, new BigDecimal("20.4")),
                                            new PointReading(2, new BigDecimal("20.5")),
                                            new PointReading(3, new BigDecimal("20.4"))),
                                    List.of(new PointReading(1, new BigDecimal("19.4")),
                                            new PointReading(2, new BigDecimal("19.5")),
                                            new PointReading(3, new BigDecimal("19.6"))))))));
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(new CalibrationView(
                    REPORTE, ReportState.BORRADOR, false, foto.metodo(), foto.reglaDecision(), foto.calculo(),
                    CalibrationEvaluator.evaluate(foto, registro, Map.of(), LocalDate.of(2026, 12, 10))));

            String x = "$.parametros[0].pruebas[0].puntos[0].";
            String r = "$.parametros[0].pruebas[1].puntos[0].";
            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(x + "lecturasPatron").isArray())
                    .andExpect(jsonPath(x + "lecturasPatron").isEmpty())
                    .andExpect(jsonPath(x + "resultado.impreso.mediaPatron").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath(r + "lecturaPatron").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath(r + "lecturasPatron.length()").value(3))
                    .andExpect(jsonPath(r + "lecturasPatron[2].secuencia").value(3))
                    .andExpect(jsonPath(r + "lecturasPatron[2].valor").value(19.6))
                    .andExpect(jsonPath(r + "lecturas.length()").value(3))
                    .andExpect(jsonPath(r + "completo").value(true))
                    // p̄ = (19,4 + 19,5 + 19,6)/3 = 19,5, sin redondear; impresa a la posicion de la U, como la media.
                    .andExpect(jsonPath(r + "referencia").value(19.5))
                    .andExpect(jsonPath(r + "resultado.impreso.mediaPatron").isString())
                    .andExpect(jsonPath(r + "resultado.impreso.media").value("20.43"))
                    .andExpect(jsonPath(r + "resultado.impreso.mediaPatron").value("19.50"));
        }

        @Test
        @DisplayName("un reporte que no es de calibracion responde 409 con su propio codigo")
        void noAplicable() throws Exception {
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class)))
                    .thenThrow(new CalibrationNotApplicableException("no se calibra"));

            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_012"));
        }

        @Test
        @DisplayName("un reporte que no existe o queda fuera del alcance responde 404")
        void inexistente() throws Exception {
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class)))
                    .thenThrow(new ServiceReportNotFoundException(REPORTE));

            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_001"));
        }

        @Test
        @DisplayName("una unidad de la plantilla que ya no esta en el catalogo responde 404 con su codigo, no 500")
        void unidadInexistente() throws Exception {
            UUID unidad = UUID.randomUUID();
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class)))
                    .thenThrow(new MeasurementUnitNotFoundException(unidad));

            mockMvc.perform(get("/v1/api/reports/" + REPORTE + "/calibration"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_014"));
        }

        @Test
        @DisplayName("el reporte dice si es de calibracion por lo que su catalogo lleva, aunque aun no tenga su seccion")
        void elReporteDiceSiEsDeCalibracion() throws Exception {
            // Uno con seccion, uno que lo es desde que existe (la orden es de calibracion y su tipo tiene plantilla,
            // y nadie ha escrito nada) y uno comun.
            ServiceReport conSeccion = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
            conSeccion.recordConditions(new AmbientConditions(BigDecimal.ONE, null, null, null, null));
            ServiceReport sinEscribir = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
            ServiceReport comun = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
            ReportCatalog deCalibracion = new ReportCatalog(List.of(), List.of(), List.of(),
                    UnaFotografia.de(UnaPlantilla.soloExactitud()));
            ReportCatalog comunDelTipo = new ReportCatalog(List.of(), List.of(), List.of());
            when(serviceReportServicePort.catalogOf(sinEscribir)).thenReturn(deCalibracion);
            when(serviceReportServicePort.catalogOf(comun)).thenReturn(comunDelTipo);
            when(serviceReportServicePort.findById(eq(sinEscribir.getId()), any(ReadScope.class)))
                    .thenReturn(sinEscribir);
            when(serviceReportServicePort.findById(eq(comun.getId()), any(ReadScope.class))).thenReturn(comun);
            when(serviceReportServicePort.findByWorkOrder(eq(comun.getIdOrdenTrabajo()), any(ReadScope.class)))
                    .thenReturn(List.of(comun, sinEscribir, conSeccion));
            // La lista pide los catalogos de todos de una vez.
            when(serviceReportServicePort.catalogsOf(List.of(comun, sinEscribir, conSeccion)))
                    .thenReturn(List.of(comunDelTipo, deCalibracion, deCalibracion));

            mockMvc.perform(get("/v1/api/reports/" + sinEscribir.getId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.calibracion").value(true));
            mockMvc.perform(get("/v1/api/reports/" + comun.getId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.calibracion").value(false));
            mockMvc.perform(get("/v1/api/reports").param("idOrdenTrabajo", comun.getIdOrdenTrabajo().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].calibracion").value(false))
                    .andExpect(jsonPath("$[1].calibracion").value(true))
                    .andExpect(jsonPath("$[2].calibracion").value(true));
        }
    }

    @Nested
    @DisplayName("Escribir")
    class Escribir {

        private void laVistaTrasEscribir() {
            CalibrationView vista = unaVista();
            when(calibrationReportServicePort.view(eq(REPORTE), any(ReadScope.class))).thenReturn(vista);
        }

        @Test
        @DisplayName("PATCH conditions pasa los cinco valores tal cual y devuelve la calibracion recalculada")
        void condiciones() throws Exception {
            laVistaTrasEscribir();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/conditions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"temperaturaInicial": 20.1, "temperaturaFinal": 20.3,
                                     "humedadInicial": 55, "humedadFinal": 56, "presion": 1013}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.idReporte").value(REPORTE.toString()));

            ArgumentCaptor<RecordCalibrationConditionsCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationConditionsCommand.class);
            verify(calibrationReportServicePort).recordConditions(comando.capture());
            assertThat(comando.getValue().id()).isEqualTo(REPORTE);
            assertThat(comando.getValue().temperaturaInicial()).isEqualByComparingTo("20.1");
            assertThat(comando.getValue().humedadFinal()).isEqualByComparingTo("56");
            assertThat(comando.getValue().presion()).isEqualByComparingTo("1013");
        }

        @Test
        @DisplayName("las condiciones llegan a medias: lo que falta llega nulo")
        void condicionesAMedias() throws Exception {
            laVistaTrasEscribir();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/conditions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"temperaturaInicial\": 20}"))
                    .andExpect(status().isOk());

            ArgumentCaptor<RecordCalibrationConditionsCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationConditionsCommand.class);
            verify(calibrationReportServicePort).recordConditions(comando.capture());
            assertThat(comando.getValue().humedadInicial()).isNull();
            assertThat(comando.getValue().presion()).isNull();
        }

        @Test
        @DisplayName("PATCH parameters/{id} pasa la resolucion, los puntos y sus lecturas, y el parametro sale de la ruta")
        void parametro() throws Exception {
            laVistaTrasEscribir();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"resolucion": 0.1, "puntos": [
                                      {"idPunto": "%s",
                                       "lecturas": [{"secuencia": 1, "valor": 100.4}, {"secuencia": 2, "valor": 100.5}]}]}
                                    """.formatted(PUNTO)))
                    .andExpect(status().isOk());

            ArgumentCaptor<RecordCalibrationParameterCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationParameterCommand.class);
            verify(calibrationReportServicePort).recordParameter(comando.capture());
            assertThat(comando.getValue().id()).isEqualTo(REPORTE);
            assertThat(comando.getValue().idParametro()).isEqualTo(PARAMETRO);
            assertThat(comando.getValue().resolucion()).isEqualByComparingTo("0.1");
            assertThat(comando.getValue().puntos()).hasSize(1);
            assertThat(comando.getValue().puntos().getFirst().idPunto()).isEqualTo(PUNTO);
            assertThat(comando.getValue().puntos().getFirst().lecturas()).hasSize(2);
        }

        @Test
        @DisplayName("un punto sin identificador o una lectura sin valor o fuera de 1..100 se rechazan con 400")
        void parametroInvalido() throws Exception {
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;

            for (String cuerpo : List.of(
                    "{\"resolucion\": 0.1, \"puntos\": [{\"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}",
                    "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                            + "\", \"lecturas\": [{\"secuencia\": 1}]}]}",
                    "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                            + "\", \"lecturas\": [{\"secuencia\": 0, \"valor\": 1}]}]}",
                    "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                            + "\", \"lecturas\": [{\"secuencia\": 101, \"valor\": 1}]}]}")) {
                mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                        .andExpect(status().isBadRequest());
            }
        }

        @Test
        @DisplayName("la resolucion sola llega al servicio con la tabla vacia, venga la lista vacia o sin venir"
                + " (2026-12-11)")
        void soloLaResolucion() throws Exception {
            laVistaTrasEscribir();
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;

            for (String cuerpo : List.of("{\"resolucion\": 0.1}", "{\"resolucion\": 0.1, \"puntos\": []}")) {
                mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                        .andExpect(status().isOk());
            }

            ArgumentCaptor<RecordCalibrationParameterCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationParameterCommand.class);
            verify(calibrationReportServicePort, org.mockito.Mockito.times(2)).recordParameter(comando.capture());
            assertThat(comando.getAllValues()).allSatisfy(c -> {
                assertThat(c.resolucion()).isEqualByComparingTo("0.1");
                assertThat(c.puntos()).isEmpty();
            });
        }

        @Test
        @DisplayName("puntos sin resolucion se rechazan en la frontera: 400 que nombra el campo, y el servicio no se"
                + " llama (2026-12-11)")
        void puntosSinResolucion() throws Exception {
            // Con el servicio respondiendo, lo unico que puede dar el 400 es la anotacion del campo.
            laVistaTrasEscribir();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_INVALID_DATA_002"))
                    .andExpect(jsonPath("$.details[0]").value("La resolución del equipo es obligatoria"));

            verify(calibrationReportServicePort, never()).recordParameter(any());
        }

        @Test
        @DisplayName("sin resolucion ni puntos tambien se rechaza en la frontera, con el mismo 400 (2026-12-11)")
        void niResolucionNiPuntos() throws Exception {
            laVistaTrasEscribir();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_INVALID_DATA_002"))
                    .andExpect(jsonPath("$.details[0]").value("La resolución del equipo es obligatoria"));

            verify(calibrationReportServicePort, never()).recordParameter(any());
        }

        @Test
        @DisplayName("un punto o una lectura nulos dentro de su lista son un 400 que lo dice, no un 500 (2026-12-11)")
        void elementosNulos() throws Exception {
            laVistaTrasEscribir();
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;

            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [null]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_INVALID_DATA_002"))
                    .andExpect(jsonPath("$.details[0]").value("Un punto de la tabla no puede ser nulo"));
            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturas\": [null]}]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_INVALID_DATA_002"))
                    .andExpect(jsonPath("$.details[0]").value("Una lectura del punto no puede ser nula"));

            verify(calibrationReportServicePort, never()).recordParameter(any());
        }

        @Test
        @DisplayName("la lectura del patron llega al comando, y un punto puede traerla sin lecturas del equipo (V71)")
        void lecturaPatron() throws Exception {
            laVistaTrasEscribir();
            UUID otroPunto = UUID.randomUUID();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"resolucion": 0.1, "puntos": [
                                      {"idPunto": "%s", "lecturaPatron": -18.4,
                                       "lecturas": [{"secuencia": 1, "valor": -18.1}]},
                                      {"idPunto": "%s", "lecturaPatron": 19.4}]}
                                    """.formatted(PUNTO, otroPunto)))
                    .andExpect(status().isOk());

            ArgumentCaptor<RecordCalibrationParameterCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationParameterCommand.class);
            verify(calibrationReportServicePort).recordParameter(comando.capture());
            assertThat(comando.getValue().puntos().get(0).lecturaPatron()).isEqualByComparingTo("-18.4");
            assertThat(comando.getValue().puntos().get(0).lecturas()).hasSize(1);
            assertThat(comando.getValue().puntos().get(1).idPunto()).isEqualTo(otroPunto);
            assertThat(comando.getValue().puntos().get(1).lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(comando.getValue().puntos().get(1).lecturas()).isEmpty();
        }

        @Test
        @DisplayName("las lecturas del patron de cada toma llegan al comando con su secuencia, tambien solas; sin ellas"
                + " llega una lista vacia (2026-12-15)")
        void lecturasPatron() throws Exception {
            laVistaTrasEscribir();
            UUID otroPunto = UUID.randomUUID();

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"resolucion": 0.1, "puntos": [
                                      {"idPunto": "%s", "lecturas": [{"secuencia": 1, "valor": 20.4}],
                                       "lecturasPatron": [{"secuencia": 2, "valor": -19.5}, {"secuencia": 1, "valor": 19.4}]},
                                      {"idPunto": "%s", "lecturas": [{"secuencia": 1, "valor": 20.4}]}]}
                                    """.formatted(PUNTO, otroPunto)))
                    .andExpect(status().isOk());

            ArgumentCaptor<RecordCalibrationParameterCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationParameterCommand.class);
            verify(calibrationReportServicePort).recordParameter(comando.capture());
            var conTomas = comando.getValue().puntos().get(0);
            assertThat(conTomas.lecturaPatron()).isNull();
            assertThat(conTomas.lecturasPatron()).extracting(RecordCalibrationParameterCommand.Reading::secuencia)
                    .containsExactly(2, 1);
            assertThat(conTomas.lecturasPatron().get(0).valor()).isEqualByComparingTo("-19.5");
            assertThat(comando.getValue().puntos().get(1).lecturasPatron()).isEmpty();
        }

        @Test
        @DisplayName("las lecturas del patron por toma tienen los topes de las del equipo: mas de 100, una nula, una"
                + " secuencia fuera de 1 a 100 o una escala desorbitada responden 400 sin llegar al servicio")
        void lecturasPatronInvalidas() throws Exception {
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;
            String muchas = String.join(",", java.util.Collections.nCopies(101, "{\"secuencia\": 1, \"valor\": 1}"));

            for (String tomas : List.of("[" + muchas + "]", "[null]", "[{\"secuencia\": 0, \"valor\": 1}]",
                    "[{\"secuencia\": 101, \"valor\": 1}]", "[{\"secuencia\": 1}]",
                    "[{\"secuencia\": 1, \"valor\": 1e-100000}]")) {
                mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON).content(
                                "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                        + "\", \"lecturasPatron\": " + tomas + "}]}"))
                        .andExpect(status().isBadRequest());
            }
            verify(calibrationReportServicePort, never()).recordParameter(any());
        }

        @Test
        @DisplayName("lo que el servicio rechaza de las tomas del patron —donde no caben, una secuencia por encima de las"
                + " repeticiones o repetida— responde 400 ERR_SERVICE_REPORT_002 con su mensaje")
        void lecturasPatronRechazadas() throws Exception {
            // Los mensajes que dan el servicio y el registro del punto, probados alli: aqui, que llegan como 400.
            for (String rechazo : List.of(
                    "El punto " + PUNTO + " del parámetro «Temperatura» es de exactitud: el patrón se lee una vez por"
                            + " punto, en lecturaPatron",
                    "El punto " + PUNTO + " del parámetro «Temperatura» declara 3 lecturas, y se recibió la del patrón"
                            + " número 4",
                    "La lectura del patrón número 2 del punto " + PUNTO + " está dos veces")) {
                org.mockito.Mockito.reset(calibrationReportServicePort);
                when(calibrationReportServicePort.recordParameter(any())).thenThrow(new IllegalArgumentException(rechazo));

                mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                        + "\", \"lecturasPatron\": [{\"secuencia\": 1, \"valor\": 20}]}]}"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_002"))
                        .andExpect(jsonPath("$.details[0]").value(rechazo));
            }
        }

        @Test
        @DisplayName("sin lectura del patron llega nula, y una con una escala fuera de lo razonable se rechaza con 400")
        void lecturaPatronAusenteOInsensata() throws Exception {
            laVistaTrasEscribir();
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;

            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}"))
                    .andExpect(status().isOk());
            ArgumentCaptor<RecordCalibrationParameterCommand> comando =
                    ArgumentCaptor.forClass(RecordCalibrationParameterCommand.class);
            verify(calibrationReportServicePort).recordParameter(comando.capture());
            assertThat(comando.getValue().puntos().getFirst().lecturaPatron()).isNull();

            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturaPatron\": 1e-100000}]}"))
                    .andExpect(status().isBadRequest());
            verify(calibrationReportServicePort).recordParameter(any());
        }

        @Test
        @DisplayName("lo que el servicio rechaza de un punto —ninguna de las dos, o la lectura del patron donde no cabe—"
                + " responde 400 con el codigo de datos invalidos")
        void lecturaPatronRechazada() throws Exception {
            when(calibrationReportServicePort.recordParameter(any())).thenThrow(new IllegalArgumentException(
                    "El punto tiene valor nominal: se compara contra él y no lleva lectura del patrón"));

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturaPatron\": 20}]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_002"))
                    .andExpect(jsonPath("$.details[0]").value(
                            "El punto tiene valor nominal: se compara contra él y no lleva lectura del patrón"));
        }

        @Test
        @DisplayName("mas de 200 puntos o mas de 100 lecturas por punto se rechazan: un tope contra las peticiones enormes")
        void topes() throws Exception {
            String ruta = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;
            String punto = "{\"idPunto\": \"" + PUNTO + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}";
            String muchosPuntos = String.join(",", java.util.Collections.nCopies(201, punto));
            String lecturas = String.join(",", java.util.Collections.nCopies(101, "{\"secuencia\": 1, \"valor\": 1}"));

            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [" + muchosPuntos + "]}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(patch(ruta).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturas\": [" + lecturas + "]}]}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("un numero con una escala desorbitada (1e-100000000) se rechaza rapido con 400, sin llegar al servicio")
        void escalaDesorbitada() throws Exception {
            String parametro = "/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO;
            String condiciones = "/v1/api/reports/" + REPORTE + "/calibration/conditions";

            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> {
                for (String numero : List.of("1e-100000000", "1e100000000")) {
                    mockMvc.perform(patch(condiciones).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"temperaturaInicial\": " + numero + "}"))
                            .andExpect(status().isBadRequest());
                    mockMvc.perform(patch(condiciones).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"presion\": " + numero + "}"))
                            .andExpect(status().isBadRequest());
                    mockMvc.perform(patch(parametro).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"resolucion\": " + numero + ", \"puntos\": [{\"idPunto\": \"" + PUNTO
                                            + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}"))
                            .andExpect(status().isBadRequest());
                    mockMvc.perform(patch(parametro).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                            + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": " + numero + "}]}]}"))
                            .andExpect(status().isBadRequest());
                }
            });

            verify(calibrationReportServicePort, never()).recordConditions(any());
            verify(calibrationReportServicePort, never()).recordParameter(any());
        }

        @Test
        @DisplayName("POST reference-standards pone el patron en el parametro de la ruta")
        void ponerPatron() throws Exception {
            laVistaTrasEscribir();

            mockMvc.perform(post("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO
                                    + "/reference-standards")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"idEquipoPatron\": \"" + PATRON + "\"}"))
                    .andExpect(status().isOk());

            ArgumentCaptor<UseCalibrationStandardCommand> comando =
                    ArgumentCaptor.forClass(UseCalibrationStandardCommand.class);
            verify(calibrationReportServicePort).useStandard(comando.capture());
            assertThat(comando.getValue())
                    .isEqualTo(new UseCalibrationStandardCommand(REPORTE, PARAMETRO, PATRON));
        }

        @Test
        @DisplayName("POST sin patron se rechaza con 400")
        void ponerPatronSinPatron() throws Exception {
            mockMvc.perform(post("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO
                                    + "/reference-standards")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("DELETE reference-standards quita el patron y responde 204")
        void quitarPatron() throws Exception {
            mockMvc.perform(delete("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO
                            + "/reference-standards/" + PATRON))
                    .andExpect(status().isNoContent());

            verify(calibrationReportServicePort)
                    .removeStandard(new RemoveCalibrationStandardCommand(REPORTE, PARAMETRO, PATRON));
        }

        @Test
        @DisplayName("un parametro que no es de la plantilla responde 404 con su propio codigo")
        void parametroInexistente() throws Exception {
            when(calibrationReportServicePort.recordParameter(any()))
                    .thenThrow(new CalibrationParameterNotFoundException(UUID.randomUUID(), PARAMETRO));

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + PUNTO
                                    + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_013"));
        }

        @Test
        @DisplayName("un reporte que no admite una calibracion responde 409 al escribir")
        void noAplicable() throws Exception {
            when(calibrationReportServicePort.recordConditions(any()))
                    .thenThrow(new CalibrationNotApplicableException("no se calibra"));

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/conditions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"temperaturaInicial\": 20}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_012"));
        }

        @Test
        @DisplayName("una regla del servicio llega como 400 y un momento que no la admite como 409")
        void reglasDelServicio() throws Exception {
            when(calibrationReportServicePort.recordConditions(any()))
                    .thenThrow(new IllegalArgumentException("La humedad esta entre 0 y 100"));
            when(calibrationReportServicePort.useStandard(any()))
                    .thenThrow(new IllegalStateException("La orden no ha empezado"));

            mockMvc.perform(patch("/v1/api/reports/" + REPORTE + "/calibration/conditions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"humedadInicial\": 101}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_002"));
            mockMvc.perform(post("/v1/api/reports/" + REPORTE + "/calibration/parameters/" + PARAMETRO
                                    + "/reference-standards")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"idEquipoPatron\": \"" + PATRON + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ERR_SERVICE_REPORT_003"));
        }
    }

    @Test
    @DisplayName("las cinco rutas de la calibracion aparecen en el grupo reports de OpenAPI")
    void recursoDocumentado() throws Exception {
        // Un patron de pathsToMatch que no casa no falla ni avisa: deja el recurso fuera de Swagger en silencio.
        String docs = mockMvc.perform(get("/v3/api-docs/reports"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(docs).contains("/v1/api/reports/{id}/calibration");
        assertThat(docs).contains("/v1/api/reports/{id}/calibration/conditions");
        assertThat(docs).contains("/v1/api/reports/{id}/calibration/parameters/{idParametro}");
        assertThat(docs).contains("/v1/api/reports/{id}/calibration/parameters/{idParametro}/reference-standards");
        assertThat(docs).contains(
                "/v1/api/reports/{id}/calibration/parameters/{idParametro}/reference-standards/{idEquipoPatron}");
        assertThat(docs).contains("CalibrationResponse");
    }
}
