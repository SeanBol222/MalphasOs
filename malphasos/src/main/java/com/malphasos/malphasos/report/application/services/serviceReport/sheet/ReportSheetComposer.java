package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import com.malphasos.malphasos.equipment.domain.intervention.ServiceInterval;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.SIN_DATO;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.conSigno;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.fechaCorta;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.lineaDeAprobacion;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.numero;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.oRaya;

import com.malphasos.malphasos.report.application.model.ApprovalLine;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.model.ReportSheet;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportStep;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.StepState;
import com.malphasos.malphasos.report.domain.serviceReport.UsedReferenceStandard;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationStandard;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compone el informe de un reporte tal como se imprime (2026-10-17): el formato «C · tablero con escudo»
 * que el usuario eligió el 2026-10-16, con las decisiones que tomó entonces. Hasta el 2026-10-17 esto lo
 * hacía el navegador, en {@code documento-reporte.ts}; con el PDF en el servidor (RF-17) se movió aquí
 * entero, para que el diseño viva en un solo sitio.
 *
 * <p><b>Lo que no se guarda, se deriva</b>, decidido por el usuario: el supervisor es el de la orden desde
 * V63 (antes, todos los que supervisaban al cliente; hasta V53, el encargado del área),
 * el próximo servicio es la fecha más la periodicidad de la orden, y la casilla de verificación metrológica
 * se marca sola si hay lecturas.
 *
 * <p><b>Es un solo informe</b>: el título es siempre el mismo, el tipo de servicio lo dicen las casillas, y
 * cada sección sale solo si tiene datos. La página 2 existe si el reporte tiene lecturas.
 *
 * <p>Sin estado y sin dependencias: lo que imprime de los demás módulos ya viene en el informe congelado.
 */
public final class ReportSheetComposer {

    /**
     * El resultado como lo dice un informe entregado: apto o no apto. Se guardan tres valores y se imprimen
     * dos; la restricción va en las observaciones, que es donde el reporte la pide.
     */
    static final Map<ServiceResult, String> APTITUD = Map.of(
            ServiceResult.OPERATIVO, "Apto para el servicio",
            ServiceResult.OPERATIVO_CON_RESTRICCIONES, "Apto para el servicio",
            ServiceResult.FUERA_DE_SERVICIO, "No apto para el servicio");

    /** Desde el 2026-12-05 la regla es de equipment, para que la hoja de vida diga lo mismo. */
    static final Map<String, Integer> MESES = ServiceInterval.MESES;

    static final Map<String, String> RIESGO = Map.of(
            "I", "Clase I", "IIA", "Clase IIa", "IIB", "Clase IIb", "III", "Clase III");

    private ReportSheetComposer() {
    }

    public static ReportSheet compose(ReportDocumentView vista) {
        ServiceReport reporte = vista.reporte();
        ReportDocument documento = vista.documento();
        ReportDocument.Orden orden = documento.orden();
        ReportDocument.Cliente cliente = documento.cliente();
        ReportDocument.Equipo equipo = documento.equipo();
        ReportDocument.Empresa empresa = documento.empresa();
        List<VerificationReading> lecturas = reporte.lecturasActivas();
        int paginas = lecturas.isEmpty() ? 1 : 2;

        LocalDate fechaDelServicio = fechaDelServicio(vista);
        String resultado = resultado(reporte);
        String verificacion = verificacion(lecturas, documento);

        return new ReportSheet(
                reporte.getEstado() != ReportState.FINALIZADO,
                reporte.numero(),
                orden.numero(),
                empresa == null ? null : empresa.nombre(),
                dataUri(vista.logo()),
                lineaDelEquipo(equipo),
                reporte.getId(),
                new ReportSheet.Estado(resultado, fechaCorta(fechaDelServicio),
                        fechaCorta(proximoServicio(fechaDelServicio, orden.periodicidad())), verificacion),
                cliente(cliente),
                new ReportSheet.Equipo(
                        oRaya(equipo.marca()) + " · " + oRaya(equipo.modelo()),
                        // El código interno es el identificador corto del equipo (V64), también en los
                        // informes cerrados antes: el congelado era el texto del cliente, que pasó a la placa.
                        oRaya(equipo.numeroInventario()),
                        ServiceReport.numeroDe(reporte.getIdEquipoCliente()),
                        cliente.area(),
                        oRaya(equipo.tecnologia()) + " · " + oRaya(equipo.uso()),
                        equipo.riesgo() == null ? SIN_DATO : RIESGO.getOrDefault(equipo.riesgo(), equipo.riesgo()),
                        alimentacion(equipo)),
                casillas(orden, lecturas),
                ingreso(reporte),
                pasos(reporte, documento),
                relato(reporte),
                empresa == null ? null : vacioANulo(empresa.aclaracion()),
                reporte.getObservaciones() == null ? "Ninguna." : reporte.getObservaciones(),
                empresa == null ? null : vacioANulo(empresa.garantia()),
                firmas(vista),
                empresa == null ? "" : unir(" · ", empresa.codigoInforme(),
                        unir(", ", empresa.direccion(), empresa.ciudad()), empresa.movil()),
                paginas,
                trazabilidad(reporte, documento),
                medidas(reporte, documento),
                equipo.numeroHojaVida());
    }

    /** El día del servicio: el del cierre, o el programado mientras es borrador. */
    static LocalDate fechaDelServicio(ReportDocumentView vista) {
        ServiceReport reporte = vista.reporte();

        return reporte.getFinalizado() != null
                ? reporte.getFinalizado().toLocalDate()
                : vista.documento().orden().fechaProgramada();
    }

    /** Apto o no apto, o «Sin registrar» mientras no se diga. */
    static String resultado(ServiceReport reporte) {
        return reporte.getResultado() == null ? "Sin registrar" : APTITUD.get(reporte.getResultado());
    }

    /** La tarjeta del cliente, la misma en los dos informes. */
    static ReportSheet.Cliente cliente(ReportDocument.Cliente cliente) {
        return new ReportSheet.Cliente(
                cliente.nombre() + " · " + oRaya(cliente.documento()),
                cliente.sede() + " · " + oRaya(cliente.ciudadSede()),
                oRaya(cliente.direccionSede()),
                unidos(cliente.responsables()),
                // Como mucho dos de cada clase, también en un informe cerrado con más (V72, V76).
                unidos(cliente.telefonosVisibles()),
                unidos(cliente.correosVisibles()));
    }

    /** Las tres firmas, las mismas en los dos informes. */
    static ReportSheet.Firmas firmas(ReportDocumentView vista) {
        String supervisor = unidos(vista.documento().cliente().responsables());
        Handover recibe = vista.recibe();
        // La línea de firma es de quien aprobó (V54); la ficha del cliente sigue diciendo quién supervisa.
        ApprovalLine aprobacion = lineaDeAprobacion(vista.aprobacion());

        return new ReportSheet.Firmas(
                oRaya(vista.documento().ingeniero()),
                dataUri(vista.firmaIngeniero()),
                aprobacion == null ? supervisor : aprobacion.nombre(),
                recibe == null ? SIN_DATO : oRaya(unir(" · ", recibe.nombre(),
                        recibe.cedula() == null ? null : "C.C. " + recibe.cedula())),
                recibe == null || recibe.cargo() == null ? "Recibe" : "Recibe · " + recibe.cargo(),
                dataUri(vista.firmaRecibe()),
                aprobacion == null ? "Supervisor responsable" : aprobacion.detalle(),
                aprobacion == null ? null : aprobacion.firma());
    }

    /**
     * El día del próximo servicio: el del servicio más la periodicidad, en meses de calendario. El 31 de
     * agosto más seis meses es el último día de febrero, no el 3 de marzo, que es lo que hace
     * {@link LocalDate#plusMonths}.
     */
    static LocalDate proximoServicio(LocalDate fecha, String periodicidad) {
        return ServiceInterval.next(fecha, periodicidad);
    }

    /**
     * «4 de 5 conformes». Solo cuentan las lecturas con tolerancia: sin ella no se sabe, y no se inventa. La
     * tolerancia es la de su verificación en el documento (V51).
     */
    static String verificacion(List<VerificationReading> lecturas, ReportDocument documento) {
        if (lecturas.isEmpty()) {
            return "Sin verificación";
        }
        List<Boolean> juzgadas = lecturas.stream()
                .map(lectura -> lectura.conforme(toleranciaDe(documento, lectura.idVerificacion())))
                .filter(Objects::nonNull)
                .toList();
        if (juzgadas.isEmpty()) {
            return lecturas.size() + (lecturas.size() == 1 ? " lectura" : " lecturas");
        }

        return juzgadas.stream().filter(Boolean::booleanValue).count() + " de " + juzgadas.size()
                + " conformes";
    }

    private static BigDecimal toleranciaDe(ReportDocument documento, UUID idVerificacion) {
        return documento.verificacion(idVerificacion).map(ReportDocument.Verificacion::tolerancia).orElse(null);
    }

    /**
     * «<b>Termohigrómetro</b> · Genérico · Digital · Serie T-9»: el tipo aparte, para la negrita, y un punto
     * también entre marca y modelo (2026-12-03, pedido por el usuario; iban con un espacio). Sin el número de
     * la hoja de vida desde el 2026-12-09, también pedido por el usuario: ya sale en la fila de estado del
     * cierre.
     */
    static ReportSheet.LineaDelEquipo lineaDelEquipo(ReportDocument.Equipo equipo) {
        return new ReportSheet.LineaDelEquipo(vacioANulo(equipo.tipo()),
                vacioANulo(unir(" · ", equipo.marca(), equipo.modelo(),
                        equipo.serie() == null ? null : "Serie " + equipo.serie())),
                vacioANulo(equipo.serie()));
    }

    /** «AC · 110 V · 60 Hz»: lo que la ficha técnica del modelo diga, en ese orden. */
    static String alimentacion(ReportDocument.Equipo equipo) {
        String linea = unir(" · ",
                equipo.alimentacion(),
                equipo.voltaje() == null ? null : numero(equipo.voltaje()) + " V",
                equipo.potencia() == null ? null : equipo.potencia() + " W",
                equipo.amperaje() == null ? null : numero(equipo.amperaje()) + " A",
                equipo.frecuencia() == null ? null : equipo.frecuencia() + " Hz");

        return oRaya(linea);
    }

    /**
     * Las cinco del informe: los tres tipos de orden, la verificación, que se marca sola, y la garantía,
     * que es una marca del correctivo en la orden (V34).
     */
    private static List<ReportSheet.Casilla> casillas(ReportDocument.Orden orden, List<VerificationReading> lecturas) {
        String tipo = orden.tipoServicio();

        return List.of(
                new ReportSheet.Casilla("Preventivo", "PREVENTIVO".equals(tipo)),
                new ReportSheet.Casilla("Correctivo", "CORRECTIVO".equals(tipo)),
                new ReportSheet.Casilla("Calibración", "CALIBRACION".equals(tipo)),
                new ReportSheet.Casilla("Verificación metrológica", !lecturas.isEmpty()),
                new ReportSheet.Casilla("Garantía", orden.garantia()));
    }

    /** Las dos filas fijas y los accesorios, con las palabras del informe impreso. */
    static List<ReportSheet.FilaDeIngreso> ingreso(ServiceReport reporte) {
        List<ReportSheet.FilaDeIngreso> filas = new ArrayList<>();
        filas.add(filaDeIngreso("Estado de la estructura física del equipo", reporte.getIngresoFisico()));
        filas.add(filaDeIngreso("Estado operativo del equipo", reporte.getIngresoOperativo()));

        if (reporte.accesoriosActivos().isEmpty()) {
            filas.add(new ReportSheet.FilaDeIngreso("Accesorios", "No tiene", SIN_DATO, false));
        }
        reporte.accesoriosActivos().forEach(accesorio -> filas.add(new ReportSheet.FilaDeIngreso(
                "Accesorio: " + accesorio.nombre(),
                accesorio.conforme() ? "Conforme" : "No conforme",
                oRaya(accesorio.observacion()),
                true)));

        return filas;
    }

    private static ReportSheet.FilaDeIngreso filaDeIngreso(String texto, IntakeCheck verificacion) {
        if (verificacion == null) {
            return new ReportSheet.FilaDeIngreso(texto, "Sin registrar", SIN_DATO, false);
        }
        String estado = switch (verificacion.estado()) {
            case CONFORME -> "Conforme";
            case NO_CONFORME -> "No conforme";
            case NO_APLICA -> "No aplica";
        };

        return new ReportSheet.FilaDeIngreso(texto, estado, oRaya(verificacion.observacion()), false);
    }

    /**
     * Los pasos del protocolo: ✓ hecho, «N/A» con su nota si no aplicó, en blanco si quedó pendiente. En el
     * orden y con el nombre del documento (V51); el estado y la nota, del reporte.
     */
    private static List<ReportSheet.Paso> pasos(ServiceReport reporte, ReportDocument documento) {
        Map<UUID, ReportStep> porProtocolo = new LinkedHashMap<>();
        reporte.getPasos().forEach(paso -> porProtocolo.put(paso.idProtocolo(), paso));

        return documento.pasos().stream()
                .filter(texto -> porProtocolo.containsKey(texto.idProtocolo()))
                .map(texto -> {
                    ReportStep paso = porProtocolo.get(texto.idProtocolo());

                    return new ReportSheet.Paso(
                            paso.estado() == StepState.HECHO ? "✓" : paso.estado() == StepState.NO_APLICA ? "N/A" : "",
                            texto.nombre(),
                            paso.estado() == StepState.NO_APLICA ? paso.nota() : null);
                })
                .toList();
    }

    /** Lo que se escribió a mano, en el orden en que pasó. Solo lo que tiene texto. */
    static List<ReportSheet.Parte> relato(ServiceReport reporte) {
        return Stream.of(
                        new ReportSheet.Parte("Falla reportada", reporte.getFallaReportada()),
                        new ReportSheet.Parte("Diagnóstico", reporte.getDiagnostico()),
                        new ReportSheet.Parte("Causa", reporte.getCausa()),
                        new ReportSheet.Parte(reporte.getPasos().isEmpty() ? "Procedimientos" : "Trabajo complementario",
                                reporte.getProcedimientos()),
                        new ReportSheet.Parte("Repuestos", reporte.getRepuestos()))
                .filter(parte -> parte.texto() != null && !parte.texto().isBlank())
                .toList();
    }

    /**
     * La trazabilidad: cada patrón una vez, aunque se usara en dos verificaciones, con las magnitudes en que
     * se usó. Con la ficha del documento (V51): la del día del cierre en uno cerrado, la de hoy en un borrador.
     */
    private static List<ReportSheet.Patron> trazabilidad(ServiceReport reporte, ReportDocument documento) {
        Map<UUID, UsedReferenceStandard> porPatron = new LinkedHashMap<>();
        Map<UUID, List<String>> magnitudes = new LinkedHashMap<>();

        for (VerificationStandard usado : reporte.patronesActivos()) {
            documento.patron(usado.idVerificacion(), usado.idEquipoPatron())
                    .ifPresent(ficha -> porPatron.putIfAbsent(ficha.id(), ficha));
            magnitudes.computeIfAbsent(usado.idEquipoPatron(), id -> new ArrayList<>())
                    .add(magnitudDe(documento, usado.idVerificacion()));
        }

        return porPatron.values().stream()
                .map(patron -> new ReportSheet.Patron(
                        patron.nombre(),
                        unir(" · ", unir(" ", patron.marca(), patron.modelo()),
                                magnitudes.get(patron.id()).stream().filter(Objects::nonNull)
                                        .collect(Collectors.joining(" y "))),
                        patron.serie(),
                        patron.codigoInterno() == null ? "" : patron.codigoInterno(),
                        oRaya(patron.rango()),
                        patron.resolucion() == null ? "" : patron.resolucion(),
                        patron.certificado(),
                        fechaCorta(patron.fechaCalibracion()),
                        "vence " + fechaCorta(patron.vencimiento()),
                        oRaya(patron.empresaCalibradora())))
                .toList();
    }

    private static String magnitudDe(ReportDocument documento, UUID idVerificacion) {
        return documento.verificaciones().stream()
                .filter(verificacion -> verificacion.id().equals(idVerificacion))
                .map(ReportDocument.Verificacion::magnitud)
                .findFirst()
                .orElse(null);
    }

    /**
     * Una sección por verificación medida, en el orden en que el tipo las declara: su tabla, su gráfica y sus
     * patrones. Las lecturas se ordenan por punto y número; sin punto, por número —X1, X2—, que es como las
     * nombran los informes de la empresa.
     *
     * <p>El error es el de la lectura, y la tolerancia la de su verificación en el documento: en un reporte
     * cerrado, la del día del cierre, de modo que si el tipo la cambió después el informe no cambia de
     * veredicto (V51; hasta entonces se copiaba en cada lectura).
     */
    private static List<ReportSheet.Medida> medidas(ServiceReport reporte, ReportDocument documento) {
        List<VerificationReading> lecturas = reporte.lecturasActivas();
        List<ReportDocument.Verificacion> declaradas = documento.verificaciones();
        Set<UUID> ids = new LinkedHashSet<>();
        lecturas.forEach(lectura -> ids.add(lectura.idVerificacion()));

        return ids.stream()
                .sorted(Comparator.comparingInt(id -> indiceOFinal(declaradas, id)))
                .map(id -> medida(reporte, documento, lecturas, declaradas.stream()
                        .filter(verificacion -> verificacion.id().equals(id)).findFirst().orElse(null), id))
                .toList();
    }

    private static ReportSheet.Medida medida(
            ServiceReport reporte, ReportDocument documento, List<VerificationReading> todas,
            ReportDocument.Verificacion declarada, UUID id) {

        Map<UUID, BigDecimal> puntos = new LinkedHashMap<>();
        Map<UUID, Integer> posiciones = new HashMap<>();
        if (declarada != null) {
            declarada.puntos().forEach(punto -> {
                puntos.put(punto.id(), punto.valor());
                posiciones.putIfAbsent(punto.id(), posiciones.size());
            });
        }
        // Dos órdenes, según de cuándo es el documento (V74, 2026-12-14). Uno congelado antes trae la cantidad
        // de lecturas por punto, y se imprime EXACTAMENTE como se firmó: por el valor del punto y, dentro de
        // él, por secuencia, con la «· n» de abajo. Uno nuevo la trae nula y sus puntos vienen en el orden que
        // el catálogo declara —80, 40, 80, 140 lpm—, que el valor no puede dar: dos puntos con el mismo valor
        // se distinguen por su posición en la lista. Las lecturas sin punto (por tomas) van por secuencia en
        // los dos. La gráfica de error recorre las filas en este mismo orden.
        boolean legado = declarada != null && declarada.cantidadDatos() != null;
        Comparator<VerificationReading> porPunto = legado
                ? Comparator.comparing(lectura -> lectura.idPuntoVerificacion() == null
                        ? BigDecimal.ZERO
                        : puntos.getOrDefault(lectura.idPuntoVerificacion(), BigDecimal.ZERO))
                : Comparator.comparingInt(lectura -> lectura.idPuntoVerificacion() == null
                        ? -1
                        : posiciones.getOrDefault(lectura.idPuntoVerificacion(), Integer.MAX_VALUE));
        List<VerificationReading> suyas = todas.stream()
                .filter(lectura -> lectura.idVerificacion().equals(id))
                .sorted(porPunto.thenComparingInt(VerificationReading::secuencia))
                .toList();

        // La unidad y la tolerancia son las de la verificación en el documento (V51): hasta entonces venían
        // copiadas en cada lectura.
        String unidad = declarada != null && declarada.unidad() != null ? declarada.unidad() : "";
        BigDecimal tolerancia = declarada == null ? null : declarada.tolerancia();
        // Solo un documento de antes de V74 puede tener varias lecturas en un punto.
        boolean variasPorPunto = legado && declarada.cantidadDatos() > 1;
        List<VerificationReading> juzgadas = suyas.stream()
                .filter(lectura -> lectura.conforme(tolerancia) != null)
                .toList();

        List<ReportSheet.Fila> filas = suyas.stream()
                .map(lectura -> new ReportSheet.Fila(
                        lectura.idPuntoVerificacion() != null
                                ? numero(puntos.getOrDefault(lectura.idPuntoVerificacion(), BigDecimal.ZERO)) + " "
                                        + unidad + (variasPorPunto ? " · " + lectura.secuencia() : "")
                                : "X" + lectura.secuencia(),
                        numero(lectura.valorPatron()),
                        numero(lectura.valorEquipo()),
                        conSigno(lectura.error()),
                        lectura.conforme(tolerancia) == null ? SIN_DATO : lectura.conforme(tolerancia) ? "Sí" : "No",
                        Boolean.FALSE.equals(lectura.conforme(tolerancia))))
                .toList();

        return new ReportSheet.Medida(
                declarada == null ? "Verificación" : declarada.magnitud(),
                unidad,
                tolerancia == null ? "sin tolerancia" : "tolerancia ±" + numero(tolerancia) + " " + unidad,
                filas,
                juzgadas.isEmpty()
                        ? suyas.size() + " lecturas, sin tolerancia con que juzgarlas"
                        : juzgadas.stream().filter(lectura -> lectura.conforme(tolerancia)).count() + " de "
                                + juzgadas.size() + " lecturas conformes",
                reporte.patronesActivos().stream()
                        .filter(usado -> usado.idVerificacion().equals(id))
                        .map(usado -> documento.patron(id, usado.idEquipoPatron())
                                .map(UsedReferenceStandard::nombre).orElse(""))
                        .collect(Collectors.joining(" · ")),
                ErrorChart.of(suyas.stream()
                        .map(lectura -> new ErrorChart.Lectura(lectura.error(), lectura.conforme(tolerancia)))
                        .toList(), tolerancia),
                tolerancia == null
                        ? "Error de cada lectura (equipo − patrón). Sin tolerancia declarada: no hay banda."
                        : "Error de cada lectura (equipo − patrón) · banda gris: tolerancia ±" + numero(tolerancia)
                                + " " + unidad + " · en rojo, fuera de ella");
    }

    /** Lo que el tipo ya no declara va al final, no al principio. */
    private static int indiceOFinal(List<ReportDocument.Verificacion> declaradas, UUID id) {
        for (int i = 0; i < declaradas.size(); i++) {
            if (declaradas.get(i).id().equals(id)) {
                return i;
            }
        }

        return Integer.MAX_VALUE;
    }

    static String unidos(List<String> valores) {
        return valores == null || valores.isEmpty() ? SIN_DATO : String.join(" · ", valores);
    }

    /** Las partes que tienen texto, unidas con el separador. */
    static String unir(String separador, String... partes) {
        return Stream.of(partes).filter(parte -> parte != null && !parte.isBlank())
                .collect(Collectors.joining(separador));
    }

    static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto;
    }

    static String dataUri(DocumentImage imagen) {
        return imagen == null ? null : imagen.dataUri();
    }
}
