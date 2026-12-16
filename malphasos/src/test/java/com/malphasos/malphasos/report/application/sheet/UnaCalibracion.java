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
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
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
    public String razonSocial = "Consultorio de Ejemplo";
    public String observaciones;
    /** La aclaración del informe de calibración de la empresa (V73); sin ella, como antes de V73. */
    public String aclaracionCalibracion;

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

    /**
     * Un punto libre de repetibilidad con el patrón leído en cada toma (2026-12-15): el mismo valor en todas, que es
     * como se leía antes con una sola lectura del patrón, y da los mismos resultados.
     */
    private static PointRecord tomas(Point punto, String patron, String... lecturas) {
        List<PointReading> valores = new ArrayList<>();
        List<PointReading> patrones = new ArrayList<>();
        for (int i = 0; i < lecturas.length; i++) {
            valores.add(new PointReading(i + 1, d(lecturas[i])));
            patrones.add(new PointReading(i + 1, d(patron)));
        }
        return new PointRecord(punto.id(), null, valores, patrones);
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
                                tomas(repT.get(0), "19.4",
                                        "20.5 20.5 20.5 20.4 20.5 20.4 20.5 20.5 20.5 20.5".split(" ")),
                                tomas(repT.get(1), "21.4", diez("22.5")),
                                tomas(repT.get(2), "19.8",
                                        "20.9 20.9 20.9 20.5 20.9 20.9 20.9 20.8 20.9 20.9".split(" ")))),
                        new ParameterRecord(humedad, HUMEDAD, d("1"), List.of(patronH), List.of(
                                lectura(exH.get(0), "55", "54"), lectura(exH.get(1), "50", "48"),
                                lectura(exH.get(2), "52", "50"), lectura(exH.get(3), "56", "55"),
                                lectura(exH.get(4), "50", "49"),
                                tomas(repH.get(0), "53", "54 54 54 54 54 54 54 54 55 54".split(" ")),
                                tomas(repH.get(1), "50", "51 50 50 50 50 50 50 50 51 50".split(" ")),
                                tomas(repH.get(2), "48", diez("49"))))));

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

    /**
     * El termohigrómetro de las maquetas Gen-TH-2 y Gen-TH-3 (2026-12-15): de termometría, con el patrón leído en cada
     * toma de la repetibilidad, que se mueve una décima entre toma y toma. La exactitud es la de
     * {@link #termohigrometro()}.
     */
    public static UnaCalibracion termohigrometroPorToma() {
        UnaCalibracion base = termohigrometro().conPlantilla(p -> enFamilia(p, CalibrationSnapshot.TERMOMETRIA));
        List<Point> repT = base.plantilla.parametros().get(0).pruebas().get(1).puntos();
        List<Point> repH = base.plantilla.parametros().get(1).pruebas().get(1).puntos();
        java.util.Map<UUID, PointRecord> tomas = new java.util.HashMap<>();
        tomas.put(repT.get(0).id(), tomasCon(repT.get(0), "19.4 19.4 19.4 19.3 19.4 19.4 19.5 19.4 19.4 19.4",
                "20.5 20.5 20.5 20.4 20.5 20.4 20.5 20.5 20.5 20.5"));
        tomas.put(repT.get(1).id(), tomasCon(repT.get(1), "21.4 21.4 21.5 21.4 21.4 21.4 21.4 21.4 21.3 21.4",
                "22.5 22.5 22.5 22.5 22.5 22.5 22.5 22.5 22.5 22.5"));
        tomas.put(repT.get(2).id(), tomasCon(repT.get(2), "19.8 19.8 19.8 19.7 19.8 19.8 19.8 19.8 19.8 19.9",
                "20.9 20.9 20.9 20.5 20.9 20.9 20.9 20.8 20.9 20.9"));
        tomas.put(repH.get(0).id(), tomasCon(repH.get(0), "53 53 53 52 53 53 54 53 53 53",
                "54 54 54 54 54 54 54 54 55 54"));
        tomas.put(repH.get(1).id(), tomasCon(repH.get(1), "50 50 51 50 50 50 50 50 49 50",
                "51 50 50 50 50 50 50 50 51 50"));
        tomas.put(repH.get(2).id(), tomasCon(repH.get(2), "48 48 48 47 48 48 48 48 48 49",
                "49 49 49 49 49 49 49 49 49 49"));

        return base.conRegistro(actual -> new CalibrationRecord(actual.condiciones(), actual.parametros().stream()
                .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(),
                        p.puntos().stream().map(punto -> tomas.getOrDefault(punto.idPunto(), punto)).toList()))
                .toList()));
    }

    /** Las tomas de un punto: lo que marcó el patrón y lo que marcó el equipo, separados por espacios y en orden. */
    private static PointRecord tomasCon(Point punto, String patron, String equipo) {
        String[] delPatron = patron.split(" ");
        String[] delEquipo = equipo.split(" ");
        List<PointReading> patrones = new ArrayList<>();
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < delPatron.length; i++) {
            patrones.add(new PointReading(i + 1, d(delPatron[i])));
        }
        for (int i = 0; i < delEquipo.length; i++) {
            lecturas.add(new PointReading(i + 1, d(delEquipo[i])));
        }
        return new PointRecord(punto.id(), null, lecturas, patrones);
    }

    /**
     * La misma calibración con la temperatura en resolución de 0,001 y −80,255 en el patrón de cada toma de su
     * repetibilidad; el equipo, de −80,111 a −80,120. Lo más ancho que se mide en renglones (2026-12-15).
     */
    public UnaCalibracion conLecturasAnchas() {
        UUID grados = plantilla.parametros().get(0).idUnidad();
        UnaCalibracion anchas = conRegistro(actual -> new CalibrationRecord(actual.condiciones(), actual.parametros()
                .stream()
                .map(p -> p.idUnidad().equals(grados)
                        ? new ParameterRecord(p.idParametro(), p.idUnidad(), d("0.001"), p.patrones(), p.puntos())
                        : p)
                .toList()));
        for (Point punto : plantilla.parametros().get(0).pruebas().get(1).puntos()) {
            List<PointReading> patron = new ArrayList<>();
            List<PointReading> equipo = new ArrayList<>();
            for (int i = 1; i <= 10; i++) {
                patron.add(new PointReading(i, d("-80.255")));
                equipo.add(new PointReading(i, d("-80.1" + (10 + i))));
            }
            anchas = anchas.conTomas(punto.id(), patron, equipo);
        }

        return anchas;
    }

    /**
     * La misma calibración con estas lecturas del patrón y del equipo en ese punto, por número de toma; si el punto no
     * tenía nada registrado, se añade al parámetro de la plantilla al que pertenece.
     */
    public UnaCalibracion conTomas(UUID idPunto, List<PointReading> patron, List<PointReading> equipo) {
        UUID suyo = plantilla.parametros().stream()
                .filter(p -> p.punto(idPunto).isPresent()).map(Parameter::id).findFirst().orElse(null);
        PointRecord nuevo = new PointRecord(idPunto, null, equipo, patron);
        return conRegistro(actual -> new CalibrationRecord(actual.condiciones(), actual.parametros().stream()
                .map(p -> {
                    List<PointRecord> puntos = new ArrayList<>(p.puntos().stream()
                            .map(punto -> punto.idPunto().equals(idPunto) ? nuevo : punto)
                            .toList());
                    if (p.idParametro().equals(suyo) && puntos.stream().noneMatch(x -> x.idPunto().equals(idPunto))) {
                        puntos.add(nuevo);
                    }
                    return new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(), puntos);
                })
                .toList()));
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

    /** Las posiciones con las que nace la prueba de una balanza en el catálogo, en el orden en que se numeran. */
    public static final List<String> POSICIONES_INICIALES = List.of(
            "Centro", "Adelante, izquierda", "Atrás, izquierda", "Atrás, derecha", "Adelante, derecha");

    /**
     * La báscula de la maqueta del lote B (Gen-Balanza-2-Rep-A, aprobada el 2026-12-14): la balanza de arriba, de la
     * familia de las balanzas y con las posiciones con que nace la prueba —cinco de exactitud, cinco posiciones y tres
     * cargas de diez lecturas—.
     */
    public static UnaCalibracion bascula() {
        return balanza().conPlantilla(plantilla -> enFamilia(conPosiciones(plantilla, POSICIONES_INICIALES),
                CalibrationSnapshot.BALANZAS));
    }

    /**
     * La báscula de la maqueta con tantas lecturas en cada carga de la repetibilidad, todas iguales a su nominal: lo
     * que alarga la tabla de lecturas en columnas.
     */
    public static UnaCalibracion bascula(int lecturasPorCarga) {
        UnaCalibracion base = bascula().conPlantilla(plantilla -> cambiarPruebas(plantilla, Test.REPETIBILIDAD,
                prueba -> new Test(prueba.id(), prueba.forma(), lecturasPorCarga, prueba.carga(), prueba.puntos())));
        for (Point punto : base.plantilla.parametros().get(0).pruebas().get(2).puntos()) {
            String[] lecturas = new String[lecturasPorCarga];
            Arrays.fill(lecturas, punto.valor().toPlainString() + ".0");
            base = base.conLecturas(punto.id(), lecturas);
        }
        return base;
    }

    /**
     * Una balanza en gramos con solo una repetibilidad de tres cargas —o las que se den— de diez lecturas, de la
     * familia de las balanzas: cada lectura es el nominal más 0, 1 o 2 veces la resolución. Lo que ensancha las columnas
     * de lecturas y de resultados con muchos decimales o con cargas grandes.
     */
    public static UnaCalibracion repetibilidadEnGramos(String resolucion, String uPatron, String emp,
            List<String> nominales) {
        UUID gramos = uuid("00000c00", 4);
        UUID masa = uuid("0000b0b0", 41);
        List<Point> puntos = nominales(401, emp, nominales.toArray(String[]::new));
        CalibrationSnapshot plantilla = new CalibrationSnapshot("Método comparativo con masas.",
                List.of(new Parameter(masa, "Masa", gramos, "g", false, List.of(
                        new Test(uuid("0000c0c0", 42), Test.REPETIBILIDAD, 10, null, puntos)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1, CalibrationSnapshot.BALANZAS);
        CalibrationStandardCopy pesa = patron(uuid("0000d0d0", 41), gramos, "Juego de pesas", "SIGMA", "Clase E2",
                "01-10", null, "CAP-10", LocalDate.of(2026, 3, 6), LocalDate.of(2027, 3, 6), "Laboratorio de Ejemplo",
                uPatron);
        BigDecimal d = d(resolucion);
        List<PointRecord> registros = new ArrayList<>();
        for (Point punto : puntos) {
            String[] valores = new String[10];
            for (int j = 0; j < 10; j++) {
                valores[j] = punto.valor().add(d.multiply(BigDecimal.valueOf(j % 3))).toPlainString();
            }
            registros.add(lectura(punto, null, valores));
        }
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("19.5"), d("19.8"), d("53"), d("55"), null),
                List.of(new ParameterRecord(masa, gramos, d, List.of(pesa), registros)));

        return new UnaCalibracion(UUID.fromString("f3f3f300-0000-4000-8000-000000000001"),
                UUID.fromString("5b07e100-0000-4000-8000-000000000003"),
                new ReportDocument.Equipo("Balanza analítica", "SCANMED", "AN-1", "SN-21", "HV-CDE-5B07E1",
                        "NT", "5B07E1", "Digital", "Pesar muestras", "I", "DC", d("3"), null, null, null,
                        "0 g a 5000 g"),
                plantilla, registro, "Diez lecturas en cada carga.");
    }

    /**
     * Una balanza de la familia en gramos con sus tres pruebas: la exactitud con una lectura por nominal, la carga en
     * cinco posiciones con esos nombres, y la repetibilidad de esas cargas con esas lecturas.
     */
    public static UnaCalibracion balanzaEnGramos(String resolucion, String uPatron, String emp, List<String> nominales,
            List<String> lecturas, String carga, List<String> nombres, List<String> enPosiciones, List<String> cargas,
            List<List<String>> repetidas) {
        UnaCalibracion base = gramos(resolucion, uPatron, emp, carga, nominales, lecturas);
        Parameter masa = base.plantilla().parametros().get(0);
        Test exactitud = masa.pruebas().stream().filter(t -> Test.EXACTITUD.equals(t.forma())).findFirst()
                .orElseThrow();
        Test posiciones = masa.pruebas().stream().filter(t -> Test.POSICIONES.equals(t.forma())).findFirst()
                .orElseThrow();

        List<Point> puntosDePosicion = new ArrayList<>();
        for (int i = 0; i < nombres.size(); i++) {
            puntosDePosicion.add(new Point(uuid("0000a0a0", 601 + i), i + 1, null, nombres.get(i), d(emp), false));
        }
        List<Point> puntosDeCarga = new ArrayList<>();
        for (int i = 0; i < cargas.size(); i++) {
            puntosDeCarga.add(new Point(uuid("0000a0a0", 701 + i), i + 1, d(cargas.get(i)), null, d(emp), false));
        }
        CalibrationSnapshot nueva = new CalibrationSnapshot(base.plantilla().metodo(), List.of(new Parameter(
                masa.id(), masa.nombre(), masa.idUnidad(), masa.unidad(), masa.resolucionEnCero(), List.of(exactitud,
                        new Test(posiciones.id(), Test.POSICIONES, 1, posiciones.carga(), puntosDePosicion),
                        new Test(uuid("0000c0c0", 70), Test.REPETIBILIDAD, repetidas.get(0).size(), null,
                                puntosDeCarga)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1, CalibrationSnapshot.BALANZAS);

        ParameterRecord antes = base.registro().parametros().get(0);
        List<UUID> exactos = exactitud.puntos().stream().map(Point::id).toList();
        List<PointRecord> puntos = new ArrayList<>(
                antes.puntos().stream().filter(p -> exactos.contains(p.idPunto())).toList());
        for (int i = 0; i < puntosDePosicion.size(); i++) {
            puntos.add(lectura(puntosDePosicion.get(i), null, enPosiciones.get(i)));
        }
        for (int i = 0; i < puntosDeCarga.size(); i++) {
            puntos.add(lectura(puntosDeCarga.get(i), null, repetidas.get(i).toArray(String[]::new)));
        }
        ParameterRecord nuevo = new ParameterRecord(antes.idParametro(), antes.idUnidad(), antes.resolucion(),
                antes.patrones(), puntos);

        return base.conPlantilla(x -> nueva).conRegistro(r -> new CalibrationRecord(r.condiciones(), List.of(nuevo)));
    }

    /** Tantas lecturas alrededor de la carga, de paso en paso: carga − 4·paso, carga − 3·paso… */
    public static List<String> alrededor(String carga, String paso, int cuantas) {
        List<String> lecturas = new ArrayList<>();
        for (int i = 0; i < cuantas; i++) {
            lecturas.add(d(carga).add(d(paso).multiply(BigDecimal.valueOf(i - 4))).toPlainString());
        }

        return lecturas;
    }

    /** Una balanza analítica de 0,0001 g, cerca de su máximo de 200 g: su exactitud cabe junto a la gráfica por poco. */
    public static UnaCalibracion analitica() {
        return balanzaEnGramos("0.0001", "0.00012", "0.001",
                List.of("50.0000", "100.0000", "150.0000", "199.9990", "200.0000"),
                List.of("50.0001", "99.9999", "150.0002", "199.9993", "199.9998"),
                "199.9990", POSICIONES_INICIALES, List.of("199.9991", "199.9989", "199.9993", "199.9987", "199.9990"),
                List.of("100.0000", "150.0000", "199.9990"),
                List.of(alrededor("100.0000", "0.0001", 10), alrededor("150.0000", "0.0001", 10),
                        alrededor("199.9990", "0.0001", 10)));
    }

    /** Una báscula de 0,01 g hasta 5000 g. */
    public static UnaCalibracion deCincoKilos() {
        return balanzaEnGramos("0.01", "0.025", "0.1",
                List.of("1000.00", "2000.00", "3000.00", "4000.00", "5000.00"),
                List.of("1000.01", "1999.99", "3000.02", "3999.98", "4999.97"),
                "5000.00", POSICIONES_INICIALES, List.of("5000.01", "4999.99", "5000.03", "4999.97", "5000.00"),
                List.of("1000.00", "2500.00", "5000.00"),
                List.of(alrededor("1000.00", "0.01", 10), alrededor("2500.00", "0.01", 10),
                        alrededor("5000.00", "0.01", 10)));
    }

    /**
     * La balanza de la maqueta {@code Gen-Balanza-2-Largos} (2026-12-16): 0,00001 g, cinco puntos de exactitud hasta
     * 220 g, una carga de 100 g en las cinco posiciones con que nace la prueba y diez lecturas en 100, 200 y 220 g.
     * Hasta ese día el informe encogía la hoja.
     */
    public static UnaCalibracion cincoDecimales() {
        return balanzaEnGramos("0.00001", "0.000015", "0.0001",
                List.of("20.00000", "50.00000", "100.00000", "200.00000", "220.00000"),
                List.of("20.00001", "49.99999", "100.00002", "199.99998", "220.00003"),
                "100.00000", POSICIONES_INICIALES,
                List.of("100.00001", "99.99999", "100.00003", "99.99997", "100.00000"),
                List.of("100.00000", "200.00000", "220.00000"),
                List.of(alrededor("100.00000", "0.00001", 10), alrededor("200.00000", "0.00001", 10),
                        alrededor("220.00000", "0.00001", 10)));
    }

    /** 0,0001 g hasta 3200 g, con diez lecturas en 1000, 2000 y 3200 g: hasta el 2026-12-16 encogía la hoja. */
    public static UnaCalibracion cuatroDecimalesHasta3200() {
        return balanzaEnGramos("0.0001", "0.00015", "0.001",
                List.of("500.0000", "1000.0000", "2000.0000", "3000.0000", "3200.0000"),
                List.of("500.0001", "999.9999", "2000.0002", "2999.9998", "3200.0003"),
                "2000.0000", POSICIONES_INICIALES,
                List.of("2000.0001", "1999.9999", "2000.0003", "1999.9997", "2000.0000"),
                List.of("1000.0000", "2000.0000", "3200.0000"),
                List.of(alrededor("1000.0000", "0.0001", 10), alrededor("2000.0000", "0.0001", 10),
                        alrededor("3200.0000", "0.0001", 10)));
    }

    /**
     * El caso extremo de la maqueta: 0,000001 g, con diez lecturas en 500, 800 y 1000 g. Hasta el 2026-12-16 Chromium
     * cortaba U, EMP y Conforme.
     */
    public static UnaCalibracion seisDecimales() {
        return seisDecimales(POSICIONES_INICIALES);
    }

    /** El caso extremo con otros nombres en las cinco posiciones. */
    public static UnaCalibracion seisDecimales(List<String> nombres) {
        return balanzaEnGramos("0.000001", "0.0000015", "0.00001",
                List.of("100.000000", "200.000000", "500.000000", "800.000000", "1000.000000"),
                List.of("100.000001", "199.999999", "500.000002", "799.999998", "1000.000003"),
                "500.000000", nombres,
                List.of("500.000001", "499.999999", "500.000003", "499.999997", "500.000000"),
                List.of("500.000000", "800.000000", "1000.000000"),
                List.of(alrededor("500.000000", "0.000001", 10), alrededor("800.000000", "0.000001", 10),
                        alrededor("1000.000000", "0.000001", 10)));
    }

    /** La misma plantilla congelada con otra familia, o sin ninguna. */
    public static CalibrationSnapshot enFamilia(CalibrationSnapshot plantilla, String familia) {
        return new CalibrationSnapshot(plantilla.metodo(), plantilla.parametros(), plantilla.reglaDecision(),
                plantilla.calculo(), familia);
    }

    /** La misma plantilla con otros nombres en las posiciones, en su orden; los puntos conservan su identificador. */
    public static CalibrationSnapshot conPosiciones(CalibrationSnapshot plantilla, List<String> nombres) {
        return cambiarPruebas(plantilla, Test.POSICIONES, prueba -> {
            List<Point> puntos = new ArrayList<>();
            for (int i = 0; i < prueba.puntos().size(); i++) {
                Point punto = prueba.puntos().get(i);
                puntos.add(new Point(punto.id(), punto.orden(), punto.valor(), nombres.get(i), punto.emp(),
                        punto.empInterpolado()));
            }
            return new Test(prueba.id(), prueba.forma(), prueba.repeticiones(), prueba.carga(), puntos);
        });
    }

    /** La misma plantilla con las pruebas de esa forma cambiadas. */
    public static CalibrationSnapshot cambiarPruebas(CalibrationSnapshot plantilla, String forma,
            UnaryOperator<Test> cambio) {
        return new CalibrationSnapshot(plantilla.metodo(), plantilla.parametros().stream()
                .map(p -> new Parameter(p.id(), p.nombre(), p.idUnidad(), p.unidad(), p.resolucionEnCero(),
                        p.pruebas().stream().map(t -> forma.equals(t.forma()) ? cambio.apply(t) : t).toList()))
                .toList(), plantilla.reglaDecision(), plantilla.calculo(), plantilla.familia());
    }

    /**
     * Una prueba de repetibilidad larga: tantos puntos de tantas lecturas, de una temperatura con nominal. Es lo que
     * no cabe en una hoja y hay que partir entre puntos.
     */
    public static UnaCalibracion repetibilidad(int cuantos, int lecturas) {
        return exactitudYRepetibilidad(0, cuantos, lecturas);
    }

    /**
     * Una temperatura con nominal con una exactitud de tantos puntos —ninguna con cero— y detrás una repetibilidad
     * de tantos puntos de tantas lecturas: lo que pone una prueba larga en una hoja ya empezada.
     */
    public static UnaCalibracion exactitudYRepetibilidad(int exactos, int cuantos, int lecturas) {
        UUID temperatura = uuid("0000b0b0", 9);
        List<Point> puntos = new ArrayList<>();
        for (int i = 0; i < cuantos; i++) {
            puntos.add(new Point(uuid("0000a0a0", 101 + i), i + 1, d(String.valueOf(20 + i)), null, d("1"), false));
        }
        List<Point> exactitud = new ArrayList<>();
        for (int i = 0; i < exactos; i++) {
            exactitud.add(new Point(uuid("0000a0a0", 301 + i), i + 1, d(String.valueOf(20 + i)), null, d("1"),
                    false));
        }
        List<Test> pruebas = new ArrayList<>();
        if (exactos > 0) {
            pruebas.add(new Test(uuid("0000c0c0", 8), Test.EXACTITUD, 1, null, exactitud));
        }
        pruebas.add(new Test(uuid("0000c0c0", 9), Test.REPETIBILIDAD, lecturas, null, puntos));
        CalibrationSnapshot plantilla = new CalibrationSnapshot("Método comparativo.",
                List.of(new Parameter(temperatura, "Temperatura", GRADOS, "°C", false, pruebas)),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);
        CalibrationStandardCopy patron = patron(uuid("0000d0d0", 9), GRADOS, "Termómetro patrón", "KTJ", "T-1",
                "77", null, "CC 1", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "Laboratorio de Ejemplo", "0.3");
        List<PointRecord> registros = new ArrayList<>();
        for (Point punto : exactitud) {
            registros.add(lectura(punto, null, punto.valor().add(d("0.2")).toPlainString()));
        }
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

    /**
     * Tantos parámetros de temperatura, cada uno con una exactitud de tantos puntos con nominal: 20 °C, 21 °C… y la
     * lectura una décima arriba. Es lo que llena —o no— las hojas de cada parámetro.
     */
    public static UnaCalibracion exactitud(int parametros, int puntos) {
        CalibrationStandardCopy patron = patron(uuid("0000d0d0", 30), GRADOS, "Termómetro patrón", "KTJ", "T-1",
                "78", null, "CC 2", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), "Laboratorio de Ejemplo", "0.3");
        List<Parameter> lista = new ArrayList<>();
        List<ParameterRecord> registros = new ArrayList<>();
        for (int p = 0; p < parametros; p++) {
            UUID id = uuid("0000b0b1", p + 1);
            List<Point> suyos = new ArrayList<>();
            List<PointRecord> leidos = new ArrayList<>();
            for (int i = 0; i < puntos; i++) {
                Point punto = new Point(uuid("0000a0a1", (p + 1) * 1000 + i), i + 1, d(String.valueOf(20 + i)), null,
                        d("1"), false);
                suyos.add(punto);
                leidos.add(lectura(punto, null, punto.valor().add(d("0.1")).toPlainString()));
            }
            lista.add(new Parameter(id, "Temperatura " + (p + 1), GRADOS, "°C", false,
                    List.of(new Test(uuid("0000c0c1", p + 1), Test.EXACTITUD, 1, null, suyos))));
            registros.add(new ParameterRecord(id, GRADOS, d("0.1"), List.of(patron), leidos));
        }
        CalibrationSnapshot plantilla = new CalibrationSnapshot("Método comparativo.", lista,
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("20"), d("20.5"), d("50"), d("51"), null), registros);

        return new UnaCalibracion(UUID.fromString("e1e1e100-0000-4000-8000-000000000001"),
                UUID.fromString("a3f9c200-0000-4000-8000-000000000003"),
                new ReportDocument.Equipo("Termómetro digital", "EQ&MD", "T-9", "SN-9", "HV-CDE-A3F9C2", "NT",
                        "A3F9C2", "Digital", "Medir temperatura", "I", "DC", d("1.5"), null, null, null, "0 °C a 50 °C"),
                plantilla, registro, "Una lectura por punto, de menor a mayor.");
    }

    /**
     * Una balanza en gramos con cargas grandes y un patrón de U grande: una exactitud con los nominales dados y una
     * lectura por punto, y una carga en dos posiciones. Lo que no lleva separador de miles.
     *
     * @param lecturas una por nominal, en su orden
     */
    public static UnaCalibracion gramos(String resolucion, String uPatron, String emp, String carga,
            List<String> nominales, List<String> lecturas) {
        UUID gramos = uuid("00000c00", 4);
        UUID masa = uuid("0000b0b0", 40);
        List<Point> exactitud = nominales(201, emp, nominales.toArray(String[]::new));
        List<Point> enPosiciones = List.of(
                new Point(uuid("0000a0a0", 251), 1, null, "Centro", d(emp), false),
                new Point(uuid("0000a0a0", 252), 2, null, "Esquina", d(emp), false));
        CalibrationSnapshot plantilla = new CalibrationSnapshot("Método comparativo con masas.",
                List.of(new Parameter(masa, "Masa", gramos, "g", false, List.of(
                        new Test(uuid("0000c0c0", 40), Test.EXACTITUD, 1, null, exactitud),
                        new Test(uuid("0000c0c0", 41), Test.POSICIONES, 1, d(carga), enPosiciones)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1);
        CalibrationStandardCopy pesa = patron(uuid("0000d0d0", 40), gramos, "Juego de pesas", "SIGMA", "Clase M1",
                "01-09", null, "CAP-9", LocalDate.of(2026, 3, 6), LocalDate.of(2027, 3, 6), "Laboratorio de Ejemplo",
                uPatron);
        List<PointRecord> puntos = new ArrayList<>();
        for (int i = 0; i < exactitud.size(); i++) {
            puntos.add(lectura(exactitud.get(i), null, lecturas.get(i)));
        }
        puntos.add(lectura(enPosiciones.get(0), null, carga));
        puntos.add(lectura(enPosiciones.get(1), null, carga));
        CalibrationRecord registro = new CalibrationRecord(
                new AmbientConditions(d("19.5"), d("19.8"), d("53"), d("55"), d("1013.2")),
                List.of(new ParameterRecord(masa, gramos, d(resolucion), List.of(pesa), puntos)));

        return new UnaCalibracion(UUID.fromString("f2f2f200-0000-4000-8000-000000000001"),
                UUID.fromString("5b07e100-0000-4000-8000-000000000002"),
                new ReportDocument.Equipo("Balanza de laboratorio", "SCANMED", "LAB-20", "SN-20", "HV-CDE-5B07E1",
                        "NT", "5B07E1", "Digital", "Pesar muestras", "I", "DC", d("3"), null, null, null,
                        "0 g a 20000 g"),
                plantilla, registro, "Cargas ascendentes y una carga en dos posiciones.");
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
        otra.razonSocial = razonSocial;
        otra.observaciones = observaciones;
        otra.aclaracionCalibracion = aclaracionCalibracion;
        return otra;
    }

    /** La misma calibración con otra plantilla: para cambiar los puntos. */
    public UnaCalibracion conPlantilla(UnaryOperator<CalibrationSnapshot> cambio) {
        UnaCalibracion otra = new UnaCalibracion(id, equipo, ficha, cambio.apply(plantilla), registro, procedimientos);
        otra.estado = estado;
        otra.resultado = resultado;
        otra.correos = correos;
        otra.razonSocial = razonSocial;
        otra.observaciones = observaciones;
        otra.aclaracionCalibracion = aclaracionCalibracion;
        return otra;
    }

    /** La misma calibración con las lecturas de ese punto cambiadas por estas; sin ninguna, el punto queda sin leer. */
    public UnaCalibracion conLecturas(UUID idPunto, String... valores) {
        return conRegistro(actual -> new CalibrationRecord(actual.condiciones(), actual.parametros().stream()
                .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(),
                        p.puntos().stream()
                                .filter(punto -> valores.length > 0 || !punto.idPunto().equals(idPunto))
                                .map(punto -> {
                                    if (!punto.idPunto().equals(idPunto)) {
                                        return punto;
                                    }
                                    List<PointReading> lecturas = new ArrayList<>();
                                    for (int i = 0; i < valores.length; i++) {
                                        lecturas.add(new PointReading(i + 1, d(valores[i])));
                                    }
                                    return new PointRecord(punto.idPunto(), punto.lecturaPatron(), lecturas,
                                            punto.lecturasPatron());
                                })
                                .toList()))
                .toList()));
    }

    /**
     * La misma calibración sin las lecturas del patrón por toma de ese punto: para un punto que la prueba pasa a tener
     * con nominal, donde no caben y lo volverían obsoleto.
     */
    public UnaCalibracion sinPatronPorToma(UUID idPunto) {
        return conRegistro(actual -> new CalibrationRecord(actual.condiciones(), actual.parametros().stream()
                .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(),
                        p.puntos().stream()
                                .map(punto -> punto.idPunto().equals(idPunto)
                                        ? new PointRecord(punto.idPunto(), punto.lecturaPatron(), punto.lecturas())
                                        : punto)
                                .toList()))
                .toList()));
    }

    /** El identificador del punto en esa posición (desde 0) de la prueba de esa forma del primer parámetro. */
    public UUID idPunto(String forma, int indice) {
        return plantilla.parametros().get(0).pruebas().stream().filter(t -> forma.equals(t.forma())).findFirst()
                .orElseThrow().puntos().get(indice).id();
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
                null, null, procedimientos, observaciones, null, null, List.of(),
                new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null), List.of(),
                null, resultado, cerrado ? DIA.atTime(LocalDateTime.of(2026, 8, 25, 16, 0).toLocalTime()) : null,
                List.of(), List.of(), true, cerrado ? documento : null, false, null, null, registro);
    }

    /** El documento sin congelar: el que compone en vivo un borrador, con la plantilla de hoy. */
    public ReportDocument documento() {
        return new ReportDocument(ReportDocument.VERSION,
                new ReportDocument.Orden("51F0B8", "CALIBRACION", false, "ANUAL", DIA),
                new ReportDocument.Cliente(razonSocial, "900.111.222-3", "Sede Principal",
                        "Calle 1 # 2-3, consultorio 4", "Ciudad de Ejemplo", "Consultorio", List.of("Carla Ruiz"),
                        List.of("300 000 0000"), correos),
                ficha,
                List.of(),
                new ReportDocument.Empresa("Servicios de Ejemplo S.A.S.", "900.000.000-0", "Carrera 1 N.º 2-3",
                        "Ciudad de Ejemplo", "300 000 0000", UnInforme.GARANTIA,
                        "Mantenimiento realizado bajo el protocolo de la empresa.", "FT-002 · Versión 1", null,
                        aclaracionCalibracion),
                "Ana Ruiz", null, List.of(), List.of(), plantilla, null);
    }

    /**
     * Cerrado con este documento tal cual, sin congelar nada más: para leer uno en versión 3 —con la plantilla y sin
     * resultados— o uno cuyos resultados congelados no son los que daría calcular hoy.
     */
    public ServiceReport cerradoCon(ReportDocument documento) {
        estado = ReportState.FINALIZADO;
        return reporte(documento);
    }

    /**
     * Los resultados congelados con el primer punto de la primera prueba cambiado: E «1.234», U «0.5» y con *, un
     * texto que ningún cálculo daría con esas lecturas. Para probar que lo cerrado se imprime tal cual se congeló.
     */
    public static ReportDocument conPrimerPuntoAlterado(ReportDocument documento) {
        CalibrationResults congelados = documento.resultadosCalibracion();
        CalibrationResults.Parametro primero = congelados.parametros().get(0);
        CalibrationResults.Prueba exactitud = primero.pruebas().get(0);
        CalibrationResults.Punto punto = exactitud.puntos().get(0);
        CalibrationResults.Resultado r = punto.resultado();
        CalibrationResults.Resultado alterado = new CalibrationResults.Resultado(r.media(), r.error(),
                r.desviacion(), r.lecturas(), r.uRepetibilidad(), r.uPatron(), r.uResolucion(),
                r.uResolucionEnCero(), r.uCombinada(), r.uExpandida(), r.conforme(), true,
                new CalibrationResults.Impreso(r.impreso().media(), "1.234", r.impreso().desviacion(), "0.5"));
        List<CalibrationResults.Punto> puntos = new java.util.ArrayList<>(exactitud.puntos());
        puntos.set(0, new CalibrationResults.Punto(punto.id(), punto.referencia(), punto.completo(), alterado));
        List<CalibrationResults.Prueba> pruebas = new java.util.ArrayList<>(primero.pruebas());
        pruebas.set(0, new CalibrationResults.Prueba(exactitud.id(), puntos));
        List<CalibrationResults.Parametro> parametros = new java.util.ArrayList<>(congelados.parametros());
        parametros.set(0, new CalibrationResults.Parametro(primero.id(), primero.obsoleto(), primero.idPatron(),
                primero.patrones(), pruebas));

        return documento.conResultadosCalibracion(new CalibrationResults(congelados.puntosTotales(),
                congelados.puntosCompletos(), congelados.obsoletos(), congelados.huerfanos(),
                congelados.hayNoConforme(), congelados.faltantes(), parametros));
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
