package com.malphasos.malphasos.report.application.sheet;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Parameter;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Point;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Test;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Los dos informes de calibración de la maqueta que el usuario aprobó el 2026-12-11 («Informe genérico» del lienzo
 * «Informe de calibración»): un termohigrómetro, dos parámetros en puntos libres, y una balanza, un parámetro con
 * nominal, tres pesas y la resolución que cuenta en cero. Las lecturas son las de la maqueta; el cliente, la empresa
 * y las personas son inventados, como los de {@link UnInforme}, porque el repositorio no lleva datos de nadie.
 *
 * <p>Se piden cerrados —lo que congela el cierre, por el mismo camino que el servicio— o como borrador, calculados en
 * vivo; y la vista y lo que dice la calibración van juntos, como los pide el compositor.
 */
public final class UnaCalibracion {

    public static final LocalDate DIA = LocalDate.of(2026, 8, 25);

    /** Una vista y lo que la calibración dice de ella. */
    public record Ejemplo(ReportDocumentView vista, CalibrationSource.Outcome calibracion) {
    }

    private final UUID id;
    private final UUID equipo;
    private final ReportDocument.Equipo ficha;
    private final CalibrationSnapshot plantilla;
    private final CalibrationRecord registro;
    private final String procedimientos;
    public ReportState estado = ReportState.FINALIZADO;
    public ServiceResult resultado = ServiceResult.OPERATIVO;
    public List<String> correos = List.of("consultorio@ejemplo.co");

    private UnaCalibracion(UUID id, UUID equipo, ReportDocument.Equipo ficha, CalibrationSnapshot plantilla,
            CalibrationRecord registro, String procedimientos) {
        this.id = id;
        this.equipo = equipo;
        this.ficha = ficha;
        this.plantilla = plantilla;
        this.registro = registro;
        this.procedimientos = procedimientos;
    }

    static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    // ---------------------------------------------------------------------------------------------- piezas

    private static UUID uuid(String prefijo, int n) {
        return UUID.fromString(String.format("%s-0000-4000-8000-%012d", prefijo, n));
    }

    private static final UUID GRADOS = uuid("00000c00", 1);
    private static final UUID HUMEDAD = uuid("00000c00", 2);
    private static final UUID KILOS = uuid("00000c00", 3);

    private static CalibrationStandardCopy patron(UUID id, UUID unidad, String nombre, String marca, String modelo,
            String serie, String codigo, String certificado, LocalDate calibrado, LocalDate vence, String calibrador,
            String u) {
        return new CalibrationStandardCopy(id, unidad, true, DIA, nombre, marca, serie, certificado, vence, modelo,
                codigo, null, null, calibrado, calibrador, d(u), d("2"));
    }

    /** Puntos sin nominal: la referencia es la lectura del patrón (V71). */
    private static List<Point> libres(int cuantos, String emp, int desde) {
        List<Point> puntos = new ArrayList<>();
        for (int i = 0; i < cuantos; i++) {
            puntos.add(new Point(uuid("0000a0a0", desde + i), i + 1, null, null, d(emp), false));
        }
        return puntos;
    }

    private static List<Point> nominales(int desde, String emp, String... valores) {
        List<Point> puntos = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            puntos.add(new Point(uuid("0000a0a0", desde + i), i + 1, d(valores[i]), null, d(emp), false));
        }
        return puntos;
    }

    private static PointRecord lectura(Point punto, String patron, String... lecturas) {
        List<PointReading> valores = new ArrayList<>();
        for (int i = 0; i < lecturas.length; i++) {
            valores.add(new PointReading(i + 1, d(lecturas[i])));
        }
        return new PointRecord(punto.id(), patron == null ? null : d(patron), valores);
    }

    private static String[] diez(String valor) {
        String[] todas = new String[10];
        Arrays.fill(todas, valor);
        return todas;
    }

    // ---------------------------------------------------------------------------------------------- los dos

    /** El termohigrómetro de la maqueta: temperatura y humedad, exactitud de cinco puntos y repetibilidad de tres. */
    public static UnaCalibracion termohigrometro() {
        UUID temperatura = uuid("0000b0b0", 1);
        UUID humedad = uuid("0000b0b0", 2);
        List<Point> exT = libres(5, "3", 1);
        List<Point> repT = libres(3, "3", 11);
        List<Point> exH = libres(5, "3", 21);
        List<Point> repH = libres(3, "3", 31);
        CalibrationSnapshot plantilla = new CalibrationSnapshot(
                "Método comparativo frente a un equipo patrón certificado por laboratorio metrológico acreditado.",
                List.of(new Parameter(temperatura, "Temperatura", GRADOS, "°C", false, List.of(
                                new Test(uuid("0000c0c0", 1), Test.EXACTITUD, 1, null, exT),
                                new Test(uuid("0000c0c0", 2), Test.REPETIBILIDAD, 10, null, repT))),
                        new Parameter(humedad, "Humedad relativa", HUMEDAD, "%HR", false, List.of(
                                new Test(uuid("0000c0c0", 3), Test.EXACTITUD, 1, null, exH),
                                new Test(uuid("0000c0c0", 4), Test.REPETIBILIDAD, 10, null, repH)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);

        UUID idPatron = uuid("0000d0d0", 1);
        LocalDate calibrado = LocalDate.of(2025, 11, 10);
        LocalDate vence = LocalDate.of(2026, 11, 10);
        CalibrationStandardCopy patronT = patron(idPatron, GRADOS, "Termohigrómetro digital", "KTJ", "TA218B", "4812",
                "3181", "CC 485407", calibrado, vence, "Laboratorio de Ejemplo", "0.3");
        CalibrationStandardCopy patronH = patron(idPatron, HUMEDAD, "Termohigrómetro digital", "KTJ", "TA218B", "4812",
                "3181", "CC 485407", calibrado, vence, "Laboratorio de Ejemplo", "2.0");

        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("19.7"), d("19.9"), d("55"), d("52"), null),
                List.of(new ParameterRecord(temperatura, GRADOS, d("0.1"), List.of(patronT), List.of(
                                lectura(exT.get(0), "19.4", "20.4"), lectura(exT.get(1), "19.3", "20.4"),
                                lectura(exT.get(2), "21.4", "22.4"), lectura(exT.get(3), "24.1", "25.5"),
                                lectura(exT.get(4), "19.8", "20.8"),
                                lectura(repT.get(0), "19.4",
                                        "20.5 20.5 20.5 20.4 20.5 20.4 20.5 20.5 20.5 20.5".split(" ")),
                                lectura(repT.get(1), "21.4", diez("22.5")),
                                lectura(repT.get(2), "19.8",
                                        "20.9 20.9 20.9 20.5 20.9 20.9 20.9 20.8 20.9 20.9".split(" ")))),
                        new ParameterRecord(humedad, HUMEDAD, d("1"), List.of(patronH), List.of(
                                lectura(exH.get(0), "55", "54"), lectura(exH.get(1), "50", "48"),
                                lectura(exH.get(2), "52", "50"), lectura(exH.get(3), "56", "55"),
                                lectura(exH.get(4), "50", "49"),
                                lectura(repH.get(0), "53", "54 54 54 54 54 54 54 54 55 54".split(" ")),
                                lectura(repH.get(1), "50", "51 50 50 50 50 50 50 50 51 50".split(" ")),
                                lectura(repH.get(2), "48", diez("49"))))));

        return new UnaCalibracion(
                UUID.fromString("8c42f100-0000-4000-8000-000000000001"),
                UUID.fromString("a3f9c200-0000-4000-8000-000000000001"),
                new ReportDocument.Equipo("Termohigrómetro digital", "EQ&MD", "DIGITAL", "ETHMX1162", "HV-CDE-A3F9C2",
                        "NT", "A3F9C2", "Digital", "Medir temperatura y humedad", "I", "DC", d("1.5"), null, null,
                        null, "−20 °C a 50 °C · 10 a 100 %HR"),
                plantilla, registro,
                "Se estabilizaron el equipo y el patrón juntos en el mismo recinto y se tomaron, en cada parámetro,"
                        + " cinco puntos de exactitud y diez lecturas en tres puntos de repetibilidad.");
    }

    /** La balanza de la maqueta: masa con nominal, tres pesas, cinco posiciones y la resolución que cuenta en cero. */
    public static UnaCalibracion balanza() {
        UUID masa = uuid("0000b0b0", 3);
        List<Point> exactitud = nominales(41, "1", "40", "60", "80", "100", "120");
        List<String> posiciones = List.of("Centro", "Adelante izq.", "Atrás izq.", "Atrás der.", "Adelante der.");
        List<Point> enPosiciones = new ArrayList<>();
        for (int i = 0; i < posiciones.size(); i++) {
            enPosiciones.add(new Point(uuid("0000a0a0", 51 + i), i + 1, null, posiciones.get(i), d("1"), false));
        }
        List<Point> repetibilidad = nominales(61, "1", "40", "80", "120");
        CalibrationSnapshot plantilla = new CalibrationSnapshot(
                "Método comparativo con masas certificadas por laboratorio metrológico acreditado, proceso realizado en"
                        + " las instalaciones del cliente.",
                List.of(new Parameter(masa, "Masa", KILOS, "kg", true, List.of(
                        new Test(uuid("0000c0c0", 5), Test.EXACTITUD, 1, null, exactitud),
                        new Test(uuid("0000c0c0", 6), Test.POSICIONES, 1, d("60"), enPosiciones),
                        new Test(uuid("0000c0c0", 7), Test.REPETIBILIDAD, 10, null, repetibilidad)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);

        LocalDate calibrado = LocalDate.of(2026, 3, 6);
        LocalDate vence = LocalDate.of(2027, 3, 6);
        List<CalibrationStandardCopy> pesas = List.of(
                patron(uuid("0000d0d0", 5), KILOS, "Pesa 5 kg", "SIGMA", "Clase M1", "01-02", null, "CAP-1642-26",
                        calibrado, vence, "Laboratorio de Ejemplo", "0.012"),
                patron(uuid("0000d0d0", 10), KILOS, "Pesa 10 kg", "SIGMA", "Clase M1", "01-04", null, "CAP-1643-26",
                        calibrado, vence, "Laboratorio de Ejemplo", "0.012"),
                patron(uuid("0000d0d0", 20), KILOS, "Pesa 20 kg", "SIGMA", "Clase M1", "01-05", null, "CAP-1644-26",
                        calibrado, vence, "Laboratorio de Ejemplo", "0.012"));

        List<PointRecord> puntos = new ArrayList<>();
        for (Point punto : exactitud) {
            puntos.add(lectura(punto, null, punto.valor().toPlainString()));
        }
        List<String> enCadaPosicion = List.of("60.0", "60.0", "60.0", "60.0", "59.9");
        for (int i = 0; i < enPosiciones.size(); i++) {
            puntos.add(lectura(enPosiciones.get(i), null, enCadaPosicion.get(i)));
        }
        for (Point punto : repetibilidad) {
            puntos.add(lectura(punto, null, diez(punto.valor().toPlainString() + ".0")));
        }
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("19.5"), d("19.8"), d("53"), d("55"), null),
                List.of(new ParameterRecord(masa, KILOS, d("0.1"), pesas, puntos)));

        return new UnaCalibracion(
                UUID.fromString("d17a9e00-0000-4000-8000-000000000001"),
                UUID.fromString("5b07e100-0000-4000-8000-000000000001"),
                new ReportDocument.Equipo("Balanza consultorio digital", "SCANMED", "SYE-907", "1XCR2032",
                        "HV-CDE-5B07E1", "NT", "5B07E1", "Digital", "Pesar pacientes", "I", "DC", d("3"), null, null,
                        null, "0 kg a 180 kg"),
                plantilla, registro,
                "Se niveló la balanza, se verificó el cero y se colocaron las pesas de forma ascendente: cinco cargas"
                        + " de exactitud, una carga de 60 kg en cinco posiciones del plato y diez lecturas en tres"
                        + " cargas.");
    }

    /**
     * Una prueba de repetibilidad larga: tantos puntos de tantas lecturas, de una temperatura con nominal. Es lo que
     * no cabe en una hoja y hay que partir entre puntos.
     */
    public static UnaCalibracion repetibilidad(int cuantos, int lecturas) {
        UUID temperatura = uuid("0000b0b0", 9);
        List<Point> puntos = new ArrayList<>();
        for (int i = 0; i < cuantos; i++) {
            puntos.add(new Point(uuid("0000a0a0", 101 + i), i + 1, d(String.valueOf(20 + i)), null, d("1"), false));
        }
        CalibrationSnapshot plantilla = new CalibrationSnapshot("Método comparativo.",
                List.of(new Parameter(temperatura, "Temperatura", GRADOS, "°C", false, List.of(
                        new Test(uuid("0000c0c0", 9), Test.REPETIBILIDAD, lecturas, null, puntos)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);
        CalibrationStandardCopy patron = patron(uuid("0000d0d0", 9), GRADOS, "Termómetro patrón", "KTJ", "T-1",
                "77", null, "CC 1", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "Laboratorio de Ejemplo", "0.3");
        List<PointRecord> registros = new ArrayList<>();
        for (Point punto : puntos) {
            String[] valores = new String[lecturas];
            for (int j = 0; j < lecturas; j++) {
                valores[j] = punto.valor().add(new BigDecimal(j % 3).movePointLeft(1)).toPlainString();
            }
            registros.add(lectura(punto, null, valores));
        }
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("20"), d("20.5"), d("50"), d("51"), null),
                List.of(new ParameterRecord(temperatura, GRADOS, d("0.1"), List.of(patron), registros)));

        return new UnaCalibracion(UUID.fromString("e0e0e000-0000-4000-8000-000000000001"),
                UUID.fromString("a3f9c200-0000-4000-8000-000000000002"),
                new ReportDocument.Equipo("Termómetro digital", "EQ&MD", "T-9", "SN-9", "HV-CDE-A3F9C2", "NT",
                        "A3F9C2", "Digital", "Medir temperatura", "I", "DC", d("1.5"), null, null, null, "0 °C a 50 °C"),
                plantilla, registro, "Diez lecturas por punto, de menor a mayor.");
    }

    // ---------------------------------------------------------------------------------------------- variantes

    /** Como borrador: se calcula en vivo, el día del servicio. */
    public UnaCalibracion borrador() {
        estado = ReportState.BORRADOR;
        resultado = null;
        return this;
    }

    /** La misma calibración con otro registro: para quitar lecturas o cambiar lo medido. */
    public UnaCalibracion conRegistro(UnaryOperator<CalibrationRecord> cambio) {
        UnaCalibracion otra = new UnaCalibracion(id, equipo, ficha, plantilla, cambio.apply(registro), procedimientos);
        otra.estado = estado;
        otra.resultado = resultado;
        otra.correos = correos;
        return otra;
    }

    /** La misma calibración con otra plantilla: para cambiar los puntos. */
    public UnaCalibracion conPlantilla(UnaryOperator<CalibrationSnapshot> cambio) {
        UnaCalibracion otra = new UnaCalibracion(id, equipo, ficha, cambio.apply(plantilla), registro, procedimientos);
        otra.estado = estado;
        otra.resultado = resultado;
        otra.correos = correos;
        return otra;
    }

    public CalibrationSnapshot plantilla() {
        return plantilla;
    }

    public CalibrationRecord registro() {
        return registro;
    }

    // ---------------------------------------------------------------------------------------------- la vista

    private ServiceReport reporte(ReportDocument documento) {
        boolean cerrado = estado == ReportState.FINALIZADO;
        return ServiceReport.rehydrate(id, UUID.fromString("51f0b800-0000-4000-8000-000000000001"), equipo, estado,
                null, null, procedimientos, null, null, null, List.of(),
                new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null), List.of(),
                null, resultado, cerrado ? DIA.atTime(LocalDateTime.of(2026, 8, 25, 16, 0).toLocalTime()) : null,
                List.of(), List.of(), true, cerrado ? documento : null, false, null, null, registro);
    }

    /** El documento sin congelar: el que compone en vivo un borrador, con la plantilla de hoy. */
    public ReportDocument documento() {
        return new ReportDocument(ReportDocument.VERSION,
                new ReportDocument.Orden("51F0B8", "CALIBRACION", false, "ANUAL", DIA),
                new ReportDocument.Cliente("Consultorio de Ejemplo", "900.111.222-3", "Sede Principal",
                        "Calle 1 # 2-3, consultorio 4", "Ciudad de Ejemplo", "Consultorio", List.of("Carla Ruiz"),
                        List.of("300 000 0000"), correos),
                ficha,
                List.of(),
                new ReportDocument.Empresa("Servicios de Ejemplo S.A.S.", "900.000.000-0", "Carrera 1 N.º 2-3",
                        "Ciudad de Ejemplo", "300 000 0000", UnInforme.GARANTIA,
                        "Mantenimiento realizado bajo el protocolo de la empresa.", "FT-002 · Versión 1", null, null),
                "Ana Ruiz", null, List.of(), List.of(), plantilla, null);
    }

    public Ejemplo ejemplo() {
        ReportDocument documento = documento();
        if (estado == ReportState.FINALIZADO) {
            documento = UnDocumento.congeladoAlCerrar(documento, reporte(documento), DIA);
        }
        ServiceReport reporte = reporte(documento);
        ReportDocument delCierre = documento;
        CalibrationSource.Outcome calibracion = CalibrationSource.of(reporte, delCierre::calibracion,
                foto -> Map.of(), DIA);

        return new Ejemplo(new ReportDocumentView(reporte, documento, null, null, null,
                estado == ReportState.FINALIZADO, null, null), calibracion);
    }
}
