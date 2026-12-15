package com.malphasos.malphasos.workorder.application.services.workOrderStandards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.ParameterOffer;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El único patrón vigente de un tipo, el que la orden pone sola (V60). Con un reloj fijo en lugar del de la
 * aplicación: la vigencia es de un día, y el día tiene que ser el de la prueba.
 */
class WorkOrderStandardsCatalogTest {

    private static final UUID TIPO = UUID.randomUUID();
    /** El 2026-11-19 en Bogotá. */
    private static final LocalDate HOY = LocalDate.of(2026, 11, 19);
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-19T15:00:00Z"), ZoneId.of("America/Bogota"));

    private final VerificationStandardsServicePort verificaciones = mock(VerificationStandardsServicePort.class);
    private final CalibrationParameterStandardsServicePort calibracion =
            mock(CalibrationParameterStandardsServicePort.class);
    private final CalibrationTemplateServicePort plantillas = mock(CalibrationTemplateServicePort.class);
    private final MetrologyCatalogServicePort metrologia = mock(MetrologyCatalogServicePort.class);
    private final ReferenceStandardServicePort patrones = mock(ReferenceStandardServicePort.class);
    private final WorkOrderStandardsCatalog catalogo =
            new WorkOrderStandardsCatalog(verificaciones, calibracion, plantillas, metrologia, patrones, RELOJ);

    /** Las dos unidades de los parametros de la plantilla de estas pruebas. */
    private static final UUID MMHG = UUID.randomUUID();
    private static final UUID LPM = UUID.randomUUID();
    private static final CalibrationParameter PRESION = parametro("Presion no invasiva", MMHG, 1);
    private static final CalibrationParameter FLUJO = parametro("Flujo", LPM, 2);

    private static CalibrationParameter parametro(String nombre, UUID unidad, int orden) {
        return new CalibrationParameter(UUID.randomUUID(), nombre, unidad, orden, false, List.of());
    }

    private ReferenceStandard unPatron(LocalDate vence, boolean activo) {
        return unPatron(vence, activo, new UUID[0]);
    }

    /** Un patron con incertidumbre declarada en esas unidades. */
    private ReferenceStandard unPatron(LocalDate vence, boolean activo, UUID... conUEn) {
        ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Pesas", null, "P-1", "CAL-1",
                vence, ReferenceStandardSheet.VACIA, activo, Arrays.stream(conUEn)
                        .map(unidad -> new StandardUncertainty(unidad, new BigDecimal("0.500000"), new BigDecimal("2.00")))
                        .toList());
        when(patrones.findById(patron.getId())).thenReturn(patron);
        return patron;
    }

    /**
     * El tipo tiene la plantilla declarada con estos parametros, en este orden, las unidades tienen simbolo y el
     * catalogo admite en cada parametro lo que se dice.
     */
    private void plantillaDeclarada(Map<CalibrationParameter, List<ReferenceStandard>> admitidos) {
        // Rehidratar la ordena por el orden de cada parametro, como la base.
        when(plantillas.templateOf(TIPO)).thenReturn(CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor", CalibrationFamily.TERMOMETRIA, true,
                "Comparacion directa", List.copyOf(admitidos.keySet()), List.of(TIPO)));
        losParametrosAdmiten(admitidos.entrySet().stream()
                .map(entrada -> CalibrationParameterStandards.rehydrate(entrada.getKey().id(),
                        entrada.getValue().stream().map(ReferenceStandard::getId).toList()))
                .toList());
        lenient().when(metrologia.findUnitById(MMHG)).thenReturn(new MeasurementUnit(MMHG, UUID.randomUUID(), "mmHg",
                "milimetro de mercurio", true));
        lenient().when(metrologia.findUnitById(LPM)).thenReturn(new MeasurementUnit(LPM, UUID.randomUUID(), "L/min",
                "litro por minuto", true));
    }

    /**
     * Los patrones que el catalogo admite en cada parametro de la plantilla del tipo, por las dos lecturas: la que
     * parte del tipo y la que parte de la plantilla ya leida.
     */
    private void losParametrosAdmiten(List<CalibrationParameterStandards> deLosParametros) {
        lenient().when(calibracion.standardsOf(TIPO)).thenReturn(deLosParametros);
        lenient().when(calibracion.standardsOfTemplate(any(CalibrationTemplate.class))).thenReturn(deLosParametros);
    }

    private void plantillaDeclarada(CalibrationParameter parametro, ReferenceStandard... admitidos) {
        plantillaDeclarada(Map.of(parametro, List.of(admitidos)));
    }

    /** Dos verificaciones del tipo: el primero en las dos, que cuenta una vez. */
    private void elTipoAdmite(ReferenceStandard primero, ReferenceStandard... resto) {
        List<UUID> segunda = new ArrayList<>(List.of(primero.getId()));
        Arrays.stream(resto).map(ReferenceStandard::getId).forEach(segunda::add);
        when(verificaciones.standardsOf(TIPO)).thenReturn(List.of(
                VerificationStandards.rehydrate(UUID.randomUUID(), List.of(primero.getId())),
                VerificationStandards.rehydrate(UUID.randomUUID(), segunda)));
    }

    @Test
    @DisplayName("con un solo vigente entre los vencidos y retirados, ese es el que se pone")
    void unoSoloVigente() {
        ReferenceStandard vigente = unPatron(HOY, true);
        ReferenceStandard vencido = unPatron(HOY.minusDays(1), true);
        ReferenceStandard retirado = unPatron(HOY.plusYears(1), false);
        elTipoAdmite(vigente, vencido, retirado);

        // El dia del vencimiento todavia vale.
        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).contains(vigente.getId());
        assertThat(catalogo.admitted(TIPO, ServiceType.PREVENTIVO))
                .containsExactlyInAnyOrder(vigente.getId(), vencido.getId(), retirado.getId());
    }

    @Test
    @DisplayName("con dos vigentes no elige, y sin ninguno tampoco")
    void variosONinguno() {
        ReferenceStandard uno = unPatron(HOY.plusMonths(1), true);
        ReferenceStandard otro = unPatron(HOY.plusMonths(2), true);
        elTipoAdmite(uno, otro);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).isEmpty();

        when(verificaciones.standardsOf(TIPO)).thenReturn(List.of());
        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).isEmpty();
    }

    /** El tipo se calibra en un parametro con estos patrones; sus verificaciones admiten otros. */
    private void laPlantillaAdmite(ReferenceStandard... delParametro) {
        when(calibracion.standardsOf(TIPO)).thenReturn(List.of(CalibrationParameterStandards.rehydrate(
                UUID.randomUUID(), Arrays.stream(delParametro).map(ReferenceStandard::getId).toList())));
    }

    @Test
    @DisplayName("en una orden de calibracion se admiten ademas los patrones de los parametros de la plantilla")
    void laCalibracionAdmiteLosDeLaPlantilla() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard deCalibracion = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        laPlantillaAdmite(deCalibracion);

        assertThat(catalogo.admitted(TIPO, ServiceType.CALIBRACION))
                .containsExactlyInAnyOrder(deVerificacion.getId(), deCalibracion.getId());
    }

    @Test
    @DisplayName("en una orden preventiva o correctiva no: un patron admitido solo para calibrar no se ofrece")
    void otroServicioNoAdmiteLosDeLaPlantilla() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard deCalibracion = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        // Estubado a proposito: sin la regla, esto es lo que entraria.
        lenient().when(calibracion.standardsOf(TIPO)).thenReturn(List.of(
                CalibrationParameterStandards.rehydrate(UUID.randomUUID(), List.of(deCalibracion.getId()))));

        assertThat(catalogo.admitted(TIPO, ServiceType.PREVENTIVO)).containsExactly(deVerificacion.getId());
        assertThat(catalogo.admitted(TIPO, ServiceType.CORRECTIVO)).containsExactly(deVerificacion.getId());
    }

    @Test
    @DisplayName("un patron admitido en dos parametros, o ademas en una verificacion, cuenta una vez")
    void sinRepetidos() {
        ReferenceStandard comun = unPatron(HOY, true);
        elTipoAdmite(comun);
        when(calibracion.standardsOf(TIPO)).thenReturn(List.of(
                CalibrationParameterStandards.rehydrate(UUID.randomUUID(), List.of(comun.getId())),
                CalibrationParameterStandards.rehydrate(UUID.randomUUID(), List.of(comun.getId()))));

        assertThat(catalogo.admitted(TIPO, ServiceType.CALIBRACION)).containsExactly(comun.getId());
    }

    @Test
    @DisplayName("el unico vigente se busca tambien entre los de la plantilla, en una orden de calibracion")
    void elUnicoVigenteDeLaCalibracion() {
        ReferenceStandard vencido = unPatron(HOY.minusDays(1), true);
        // Con U en la unidad del parametro: desde el 2026-12-11 solo cuenta el que llega a un parametro.
        ReferenceStandard vigente = unPatron(HOY, true, MMHG);
        elTipoAdmite(vencido);
        plantillaDeclarada(PRESION, vigente);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(vigente.getId());
        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).isEmpty();
    }

    // --- Los parametros de la plantilla, en la respuesta de la orden (2026-12-11) ---

    @Test
    @DisplayName("una orden de calibracion con la plantilla declarada da sus parametros en el orden de la plantilla")
    void losParametrosEnSuOrden() {
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        Map<CalibrationParameter, List<ReferenceStandard>> admitidos = new LinkedHashMap<>();
        // Declarados al reves de su orden: la plantilla manda.
        admitidos.put(FLUJO, List.of());
        admitidos.put(PRESION, List.of(simulador));
        plantillaDeclarada(admitidos);

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::nombre, ParameterOffer::idUnidad,
                        ParameterOffer::unidad)
                .containsExactly(
                        tuple(PRESION.id(), "Presion no invasiva", MMHG, "mmHg"),
                        tuple(FLUJO.id(), "Flujo", LPM, "L/min"));
    }

    @Test
    @DisplayName("cada parametro lleva los patrones que el catalogo admite para el, y ninguno si no admite")
    void losAdmitidosDeCadaParametro() {
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        ReferenceStandard manometro = unPatron(HOY, true, MMHG);
        ReferenceStandard analizador = unPatron(HOY, true, LPM);
        Map<CalibrationParameter, List<ReferenceStandard>> admitidos = new LinkedHashMap<>();
        admitidos.put(PRESION, List.of(simulador, manometro));
        admitidos.put(FLUJO, List.of(analizador));
        plantillaDeclarada(admitidos);

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::admitidos)
                .containsExactly(
                        tuple(PRESION.id(), Set.of(simulador.getId(), manometro.getId())),
                        tuple(FLUJO.id(), Set.of(analizador.getId())));

        // Un parametro sin patrones declarados sale igual, con la lista vacia.
        losParametrosAdmiten(List.of(
                CalibrationParameterStandards.rehydrate(PRESION.id(), List.of(simulador.getId()))));
        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::admitidos)
                .containsExactly(
                        tuple(PRESION.id(), Set.of(simulador.getId())),
                        tuple(FLUJO.id(), Set.of()));
    }

    @Test
    @DisplayName("en una orden preventiva o correctiva no hay parametros, aunque el tipo tenga la plantilla declarada")
    void sinParametrosFueraDeLaCalibracion() {
        // Estubado a proposito: sin la regla del tipo de servicio, esto es lo que saldria.
        lenient().when(plantillas.templateOf(TIPO)).thenReturn(
                CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor", CalibrationFamily.TERMOMETRIA, true, "Comparacion directa", List.of(PRESION), List.of(TIPO)));
        losParametrosAdmiten(List.of(
                CalibrationParameterStandards.rehydrate(PRESION.id(), List.of(UUID.randomUUID()))));
        lenient().when(metrologia.findUnitById(MMHG)).thenReturn(new MeasurementUnit(MMHG, UUID.randomUUID(), "mmHg",
                "milimetro de mercurio", true));

        assertThat(catalogo.offer(TIPO, ServiceType.PREVENTIVO).parametros()).isEmpty();
        assertThat(catalogo.offer(TIPO, ServiceType.CORRECTIVO).parametros()).isEmpty();
        // Ni siquiera se pregunta por la plantilla ni por los patrones de sus parametros fuera de una calibracion.
        verify(plantillas, never()).templateOf(TIPO);
        verify(calibracion, never()).standardsOfTemplate(any());
    }

    @Test
    @DisplayName("la oferta admite lo mismo que se acepta al asignar: los de las verificaciones y, en una orden de"
            + " calibracion, los de los parametros")
    void laOfertaAdmiteLoQueSeAcepta() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        elTipoAdmite(deVerificacion);
        plantillaDeclarada(PRESION, simulador);

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).admitidos())
                .containsExactlyInAnyOrder(deVerificacion.getId(), simulador.getId())
                .isEqualTo(catalogo.admitted(TIPO, ServiceType.CALIBRACION));
        assertThat(catalogo.offer(TIPO, ServiceType.PREVENTIVO).admitidos())
                .containsExactly(deVerificacion.getId())
                .isEqualTo(catalogo.admitted(TIPO, ServiceType.PREVENTIVO));
    }

    @Test
    @DisplayName("en una orden de calibracion sin la plantilla declarada la oferta admite los de las verificaciones")
    void laOfertaSinPlantilla() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        when(plantillas.templateOf(TIPO)).thenReturn(CalibrationTemplate.undeclared());
        losParametrosAdmiten(List.of());

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).admitidos()).containsExactly(deVerificacion.getId());
    }

    @Test
    @DisplayName("en una orden de calibracion sin la plantilla declarada no hay parametros")
    void sinParametrosSinPlantilla() {
        when(plantillas.templateOf(TIPO)).thenReturn(CalibrationTemplate.undeclared());
        losParametrosAdmiten(List.of());

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros()).isEmpty();
    }

    // --- El unico que la orden pone sola, en un tipo que se calibra (2026-12-11) ---

    @Test
    @DisplayName("en un tipo que se calibra, uno de verificacion vigente no cuenta: se pone solo el que llega al parametro")
    void soloCuentaElQueLlegaNoElDeVerificacion() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        elTipoAdmite(deVerificacion);
        plantillaDeclarada(PRESION, simulador);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(simulador.getId());
    }

    @Test
    @DisplayName("en un tipo que se calibra, uno sin U en la unidad del parametro no cuenta, aunque la tenga en otra")
    void soloCuentaElQueTieneUEnLaUnidad() {
        ReferenceStandard sinU = unPatron(HOY, true);
        ReferenceStandard enOtraUnidad = unPatron(HOY, true, LPM);
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        elTipoAdmite(simulador);
        plantillaDeclarada(PRESION, sinU, enOtraUnidad, simulador);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(simulador.getId());
    }

    @Test
    @DisplayName("en un tipo que se calibra, uno retirado o vencido no cuenta aunque tenga U en la unidad")
    void soloCuentaElActivoYVigente() {
        ReferenceStandard retirado = unPatron(HOY, false, MMHG);
        ReferenceStandard vencido = unPatron(HOY.minusDays(1), true, MMHG);
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        plantillaDeclarada(PRESION, retirado, vencido, simulador);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(simulador.getId());
    }

    @Test
    @DisplayName("un patron que llega a dos parametros cuenta una vez y se pone solo")
    void elQueLlegaADosParametros() {
        ReferenceStandard analizador = unPatron(HOY, true, MMHG, LPM);
        Map<CalibrationParameter, List<ReferenceStandard>> admitidos = new LinkedHashMap<>();
        admitidos.put(PRESION, List.of(analizador));
        admitidos.put(FLUJO, List.of(analizador));
        plantillaDeclarada(admitidos);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(analizador.getId());
    }

    @Test
    @DisplayName("con dos que llegan no se pone ninguno, aunque cada uno llegue a un parametro distinto")
    void conDosQueLleganNoElige() {
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        ReferenceStandard analizador = unPatron(HOY, true, LPM);
        Map<CalibrationParameter, List<ReferenceStandard>> admitidos = new LinkedHashMap<>();
        admitidos.put(PRESION, List.of(simulador));
        admitidos.put(FLUJO, List.of(analizador));
        plantillaDeclarada(admitidos);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).isEmpty();
    }

    @Test
    @DisplayName("en un tipo que se calibra sin ninguno que llegue no se pone nada, aunque haya uno de verificacion")
    void sinNingunoQueLlegue() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard sinU = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        plantillaDeclarada(PRESION, sinU);

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).isEmpty();
    }

    @Test
    @DisplayName("en una orden preventiva con la plantilla declarada la regla es la de siempre: cuentan los de verificacion")
    void elMantenimientoNoCambia() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        // Estubado a proposito: con la regla de la calibracion, el de verificacion no contaria y no se pondria nada.
        lenient().when(plantillas.templateOf(TIPO)).thenReturn(
                CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor", CalibrationFamily.TERMOMETRIA, true, "Comparacion directa", List.of(PRESION), List.of(TIPO)));

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).contains(deVerificacion.getId());
        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CORRECTIVO)).contains(deVerificacion.getId());
        // Ni siquiera se pregunta por la plantilla fuera de una calibracion.
        verify(plantillas, never()).templateOf(TIPO);
    }

    @Test
    @DisplayName("en una orden de calibracion sin la plantilla declarada la regla es la de siempre")
    void sinPlantillaNoCambia() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        elTipoAdmite(deVerificacion);
        when(plantillas.templateOf(TIPO)).thenReturn(CalibrationTemplate.undeclared());
        when(calibracion.standardsOf(TIPO)).thenReturn(List.of());

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(deVerificacion.getId());
    }

    @Test
    @DisplayName("en una orden preventiva uno que llegaria a un parametro no desplaza al de verificacion")
    void elPreventivoNoMiraLosParametros() {
        ReferenceStandard deVerificacion = unPatron(HOY, true);
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        elTipoAdmite(deVerificacion);
        // Estubado a proposito: sin la regla del tipo de servicio, la orden tomaria el camino de la calibracion y
        // pondria el simulador, que es el unico que llega. Asi la prueba falla por el patron equivocado y no por un
        // doble sin estubar.
        lenient().when(plantillas.templateOf(TIPO)).thenReturn(
                CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor", CalibrationFamily.TERMOMETRIA, true, "Comparacion directa", List.of(PRESION), List.of(TIPO)));
        losParametrosAdmiten(List.of(
                CalibrationParameterStandards.rehydrate(PRESION.id(), List.of(simulador.getId()))));

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).contains(deVerificacion.getId());
    }

    @Test
    @DisplayName("el dia es el de Bogota: a las diez de la noche del dia del vencimiento el patron todavia se pone,"
            + " aunque en UTC ya sea el dia siguiente")
    void elDiaDelVencimientoEsElDeBogota() {
        // 2026-11-20 a las 03:00 en UTC son las 22:00 del 2026-11-19 en Bogota, el ultimo dia de los dos patrones.
        WorkOrderStandardsCatalog deNoche = new WorkOrderStandardsCatalog(verificaciones, calibracion, plantillas,
                metrologia, patrones, Clock.fixed(Instant.parse("2026-11-20T03:00:00Z"), ZoneId.of("America/Bogota")));
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        plantillaDeclarada(PRESION, simulador);
        ReferenceStandard pesas = unPatron(HOY, true);
        elTipoAdmite(pesas);

        assertThat(deNoche.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(simulador.getId());
        assertThat(deNoche.onlyCurrent(TIPO, ServiceType.PREVENTIVO)).contains(pesas.getId());
    }

    @Test
    @DisplayName("los patrones de un parametro que ya no esta en la plantilla no cuentan para ponerlo solo, ni el"
            + " parametro sale entre los de la orden")
    void unParametroRetiradoNoCuenta() {
        ReferenceStandard simulador = unPatron(HOY, true, MMHG);
        // Llegaria a un parametro en mmHg si el retirado contara: con el, serian dos y no se pondria ninguno.
        ReferenceStandard delRetirado = unPatron(HOY, true, MMHG);
        CalibrationParameter retirado = parametro("Presion invasiva", MMHG, 2);
        when(plantillas.templateOf(TIPO)).thenReturn(
                CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor", CalibrationFamily.TERMOMETRIA, true, "Comparacion directa", List.of(PRESION), List.of(TIPO)));
        losParametrosAdmiten(List.of(
                CalibrationParameterStandards.rehydrate(PRESION.id(), List.of(simulador.getId())),
                CalibrationParameterStandards.rehydrate(retirado.id(), List.of(delRetirado.getId()))));
        lenient().when(metrologia.findUnitById(MMHG)).thenReturn(new MeasurementUnit(MMHG, UUID.randomUUID(), "mmHg",
                "milimetro de mercurio", true));

        assertThat(catalogo.onlyCurrent(TIPO, ServiceType.CALIBRACION)).contains(simulador.getId());
        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::admitidos)
                .containsExactly(tuple(PRESION.id(), Set.of(simulador.getId())));
    }

    @Test
    @DisplayName("un parametro en una unidad retirada sale igual, con su simbolo: la plantilla la sigue usando")
    void unaUnidadRetiradaSaleConSuSimbolo() {
        plantillaDeclarada(PRESION);
        when(metrologia.findUnitById(MMHG)).thenReturn(new MeasurementUnit(MMHG, UUID.randomUUID(), "mmHg",
                "milimetro de mercurio", false));

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::unidad, ParameterOffer::admitidos)
                .containsExactly(tuple(PRESION.id(), "mmHg", Set.of()));
    }

    @Test
    @DisplayName("dos parametros en la misma unidad preguntan su simbolo una vez")
    void elSimboloSeLeeUnaVezPorUnidad() {
        CalibrationParameter sistolica = parametro("Sistolica", MMHG, 1);
        CalibrationParameter diastolica = parametro("Diastolica", MMHG, 2);
        Map<CalibrationParameter, List<ReferenceStandard>> admitidos = new LinkedHashMap<>();
        admitidos.put(sistolica, List.of());
        admitidos.put(diastolica, List.of());
        plantillaDeclarada(admitidos);

        assertThat(catalogo.offer(TIPO, ServiceType.CALIBRACION).parametros())
                .extracting(ParameterOffer::nombre, ParameterOffer::unidad)
                .containsExactly(tuple("Sistolica", "mmHg"),
                        tuple("Diastolica", "mmHg"));
        verify(metrologia, times(1)).findUnitById(MMHG);
    }
}
