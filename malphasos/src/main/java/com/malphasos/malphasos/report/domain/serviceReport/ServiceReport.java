package com.malphasos.malphasos.report.domain.serviceReport;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportConditionsRecordedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportDeactivatedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportFilledEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportFinishedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportHandedOverEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportIntakeRecordedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportOpenedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportParameterCalibratedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportPayload;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportReceiptSignedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportStandardChosenEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportStandardRemovedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportStepMarkedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportVerifiedEvent;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Lo que se hizo sobre un equipo concreto de una orden de trabajo.
 *
 * <p>La orden dice <b>qué se va a hacer</b>; este agregado dice <b>qué se encontró, qué se hizo y cómo
 * quedó el equipo</b>. Hay <b>uno por equipo de la orden</b>, no uno por orden: lo pide RF-09 con esas
 * palabras y es lo que ocurre en campo, donde cada equipo se interviene y se entrega por separado.
 *
 * <p><b>Nace vacío.</b> Los cinco campos de RF-15 —falla reportada, diagnóstico, procedimientos,
 * observaciones y resultado— son opcionales mientras el reporte está en {@link ReportState#BORRADOR},
 * porque el reporte se abre al llegar al equipo y se llena allí. Al cerrarlo se exigen dos:
 * procedimientos y resultado, que son qué se hizo y cómo quedó. Falla y diagnóstico se quedan
 * opcionales incluso al cerrar, porque un preventivo que sale bien no tiene ninguna de las dos.
 *
 * <p><b>No copia nada de la orden.</b> Cliente, sede, tipo de servicio y responsables se consultan por
 * el identificador de la orden, que es lo que RF-11 llama autocompletar. La orden ya los congeló al
 * crearse; una tercera copia habría que mantenerla de acuerdo con las otras dos.
 *
 * <p><b>Lo que este agregado no puede comprobar</b>, y por eso vive en el servicio de aplicación: que
 * la orden exista y esté activa, que el equipo esté en su alcance, que el tipo de ese equipo se
 * verifique de la forma en que dicen las lecturas, y que cada punto pertenezca a ese tipo. Todo eso
 * exige consultar otros módulos. Aquí solo se defiende lo que se decide con lo que el reporte tiene
 * delante.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ServiceReport extends AggregateRoot {

    @EqualsAndHashCode.Include
    private final UUID id;

    /** Orden de la que cuelga. No cambia: un reporte no se muda de orden. */
    private final UUID idOrdenTrabajo;

    /** Equipo del que habla. Tampoco cambia. */
    private final UUID idEquipoCliente;

    private ReportState estado;

    private String fallaReportada;

    private String diagnostico;

    private String procedimientos;

    private String observaciones;

    /** Por qué falló, según el ingeniero. Sobre todo de un correctivo; desde V24. */
    private String causa;

    /** Repuestos cambiados, en texto libre. Desde V24. */
    private String repuestos;

    /**
     * Contra qué patrones se tomaron las lecturas de cada verificación, copiados como estaban ese día,
     * retirados incluidos. Desde V30 (2026-10-16); con V27 era un solo patrón por reporte.
     */
    private final List<VerificationStandard> patrones = new ArrayList<>();

    /** Cómo llegó la estructura física del equipo. Nulo mientras no se registre. Desde V31. */
    private IntakeCheck ingresoFisico;

    /** Cómo llegó funcionando el equipo. Nulo mientras no se registre. Desde V31. */
    private IntakeCheck ingresoOperativo;

    /** Los accesorios con que llegó, retirados incluidos, como las lecturas. Desde V31. */
    private final List<ReportAccessory> accesorios = new ArrayList<>();

    /** Quién recibió el equipo al entregarlo. Nulo mientras no se diga. Desde V31. */
    private Handover recibe;

    private ServiceResult resultado;

    /** Cuándo se cerró, que es cuándo se prestó el servicio de verdad. Nulo en borrador. */
    private LocalDateTime finalizado;

    /**
     * Las lecturas de la verificación, retiradas incluidas.
     *
     * <p>Se conservan las retiradas por lo mismo que en el tipo de equipo: aquí nada se borra, y una
     * lectura corregida sigue formando parte de lo que pasó.
     */
    private final List<VerificationReading> lecturas = new ArrayList<>();

    /**
     * Los pasos del protocolo preventivo, copiados al abrir el reporte y en su orden. Vacía en un
     * correctivo, en un tipo sin protocolos y en los reportes abiertos antes de V22.
     */
    private final List<ReportStep> pasos = new ArrayList<>();

    private boolean estadoActivo;

    /**
     * Lo que el informe imprime y no es del reporte, congelado al cerrar (2026-10-17). Nulo en un
     * borrador, que lo compone en vivo, y en un cerrado antes de que existiera, hasta congelarlo tarde.
     */
    private ReportDocument documento;

    /**
     * Si el documento se congeló después del cierre, con los datos del día en que se congeló y no los
     * del servicio: los reportes cerrados antes del 2026-10-17. Decidido por el usuario: que se sepa.
     */
    private boolean documentoTardio;

    /** La firma de quien recibe (V39). Nula mientras no firme; una vez puesta no cambia. */
    private ReceiptSignature firmaRecibe;

    /**
     * Quien recibió, si es una persona registrada (V55, 2026-11-01): el supervisor del cliente que recibe y
     * aprueba a la vez. Con ella {@link #recibe} va nulo: su nombre no se copia, se lee de su ficha.
     */
    private UUID idRecibe;

    /**
     * La sección de calibración (lote 2, 2026-12-10): condiciones ambientales, y por parámetro de la
     * plantilla del tipo su resolución, sus patrones y sus lecturas. Nula en un reporte que no es de
     * calibración. Con ella el reporte no tiene lecturas ni patrones de verificación, y al revés.
     */
    private CalibrationRecord calibracion;

    /** Lo que cabe en la descripción de una intervención de la hoja de vida: {@code varchar(500)}. */
    static final int LARGO_DESCRIPCION_DEL_SERVICIO = 500;

    private ServiceReport(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo) {

        this.id = id;
        this.idOrdenTrabajo = idOrdenTrabajo;
        this.idEquipoCliente = idEquipoCliente;
        this.estado = estado;
        this.fallaReportada = fallaReportada;
        this.diagnostico = diagnostico;
        this.procedimientos = procedimientos;
        this.observaciones = observaciones;
        this.resultado = resultado;
        this.finalizado = finalizado;
        this.estadoActivo = estadoActivo;

        if (lecturas != null) {
            this.lecturas.addAll(lecturas);
        }
        // Sin orden propio desde V51: la posición de cada paso es la de su protocolo en el tipo, y la dice
        // el catálogo en un borrador y el documento en uno cerrado.
        if (pasos != null) {
            this.pasos.addAll(pasos);
        }
    }

    /** Cuántos caracteres del identificador forman el número del reporte (V28). */
    public static final int LARGO_NUMERO = 6;

    /**
     * El número con que se cita el reporte: los seis primeros caracteres de su identificador, en
     * mayúsculas, como un commit de git (decidido por el usuario el 2026-10-16). Único: lo garantiza el
     * índice de V28 y quien abre el reporte elige otro identificador si el prefijo está tomado.
     */
    public String numero() {
        return numeroDe(id);
    }

    public static String numeroDe(UUID id) {
        return id.toString().substring(0, LARGO_NUMERO).toUpperCase(java.util.Locale.ROOT);
    }

    /** Abre el reporte de un equipo de una orden, sin pasos de protocolo: un correctivo. */
    public static ServiceReport open(UUID idOrdenTrabajo, UUID idEquipoCliente) {
        return open(idOrdenTrabajo, idEquipoCliente, List.of());
    }

    /**
     * Abre el reporte de un equipo de una orden. Nace en borrador, vacío y sin lecturas, con los pasos
     * del protocolo que se le den —los del preventivo del tipo del equipo— pendientes y en su orden.
     *
     * <p>Qué pasos le tocan lo decide el servicio, que es quien sabe el tipo de servicio de la orden y
     * el tipo del equipo. Aquí solo se exige que no se repita un protocolo: es lo que identifica un paso
     * desde V51, y lo mismo que impide el índice único de la tabla.
     */
    public static ServiceReport open(UUID idOrdenTrabajo, UUID idEquipoCliente, List<ReportStep> pasos) {
        List<ReportStep> copiados = pasos == null ? List.of() : List.copyOf(pasos);

        if (copiados.stream().map(ReportStep::idProtocolo).distinct().count() != copiados.size()) {
            throw new IllegalArgumentException("Un reporte no repite un protocolo entre sus pasos");
        }

        ServiceReport reporte = new ServiceReport(
                UUID.randomUUID(),
                exigir(idOrdenTrabajo, "orden de trabajo"),
                exigir(idEquipoCliente, "equipo"),
                ReportState.BORRADOR,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                copiados,
                true);

        reporte.registerEvent(new ServiceReportOpenedEvent(
                reporte.metadataFor(ServiceReportOpenedEvent.TYPE), reporte.payload()));

        return reporte;
    }

    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            boolean estadoActivo) {

        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico,
                procedimientos, observaciones, resultado, finalizado, lecturas, List.of(), estadoActivo);
    }

    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo) {

        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico,
                procedimientos, observaciones, null, null, resultado, finalizado, lecturas, pasos,
                estadoActivo);
    }

    /** Con la causa y los repuestos de V24, sin el patrón de V27. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo) {

        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico,
                procedimientos, observaciones, causa, repuestos, null, resultado, finalizado, lecturas, pasos,
                estadoActivo);
    }

    /** Con la causa y los repuestos de V24 y los patrones de V30, sin lo de V31. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo) {

        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico,
                procedimientos, observaciones, causa, repuestos, patrones, null, null, List.of(), null, resultado,
                finalizado, lecturas, pasos, estadoActivo);
    }

    /**
     * La rehidratación completa: con la causa y los repuestos de V24, los patrones de V30 y el ingreso,
     * los accesorios y quién recibe de V31.
     */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            IntakeCheck ingresoFisico,
            IntakeCheck ingresoOperativo,
            Collection<ReportAccessory> accesorios,
            Handover recibe,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo) {
        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico, procedimientos,
                observaciones, causa, repuestos, patrones, ingresoFisico, ingresoOperativo, accesorios, recibe,
                resultado, finalizado, lecturas, pasos, estadoActivo, null, false);
    }

    /** La rehidratación completa desde V37: con el documento congelado al cerrar. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            IntakeCheck ingresoFisico,
            IntakeCheck ingresoOperativo,
            Collection<ReportAccessory> accesorios,
            Handover recibe,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo,
            ReportDocument documento,
            boolean documentoTardio) {
        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico, procedimientos,
                observaciones, causa, repuestos, patrones, ingresoFisico, ingresoOperativo, accesorios, recibe,
                resultado, finalizado, lecturas, pasos, estadoActivo, documento, documentoTardio, null);
    }

    /** La rehidratación desde V39: con la firma de quien recibe, escrito en texto. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            IntakeCheck ingresoFisico,
            IntakeCheck ingresoOperativo,
            Collection<ReportAccessory> accesorios,
            Handover recibe,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo,
            ReportDocument documento,
            boolean documentoTardio,
            ReceiptSignature firmaRecibe) {
        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico, procedimientos,
                observaciones, causa, repuestos, patrones, ingresoFisico, ingresoOperativo, accesorios, recibe,
                resultado, finalizado, lecturas, pasos, estadoActivo, documento, documentoTardio, firmaRecibe, null);
    }

    /** La rehidratación completa desde V55: quien recibe puede ser una persona registrada. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            IntakeCheck ingresoFisico,
            IntakeCheck ingresoOperativo,
            Collection<ReportAccessory> accesorios,
            Handover recibe,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo,
            ReportDocument documento,
            boolean documentoTardio,
            ReceiptSignature firmaRecibe,
            UUID idRecibe) {
        return rehydrate(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada, diagnostico, procedimientos,
                observaciones, causa, repuestos, patrones, ingresoFisico, ingresoOperativo, accesorios, recibe,
                resultado, finalizado, lecturas, pasos, estadoActivo, documento, documentoTardio, firmaRecibe,
                idRecibe, null);
    }

    /** La rehidratación completa del lote 2 de calibración: con la sección de calibración, nula si no la tiene. */
    public static ServiceReport rehydrate(
            UUID id,
            UUID idOrdenTrabajo,
            UUID idEquipoCliente,
            ReportState estado,
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            Collection<VerificationStandard> patrones,
            IntakeCheck ingresoFisico,
            IntakeCheck ingresoOperativo,
            Collection<ReportAccessory> accesorios,
            Handover recibe,
            ServiceResult resultado,
            LocalDateTime finalizado,
            Collection<VerificationReading> lecturas,
            Collection<ReportStep> pasos,
            boolean estadoActivo,
            ReportDocument documento,
            boolean documentoTardio,
            ReceiptSignature firmaRecibe,
            UUID idRecibe,
            CalibrationRecord calibracion) {

        // Sin validar: leer de la base no es un hecho del dominio, y una fila vieja que ya no cumple una
        // regla nueva tiene que poder cargarse para poder corregirla.
        ServiceReport reporte = new ServiceReport(id, idOrdenTrabajo, idEquipoCliente, estado, fallaReportada,
                diagnostico, procedimientos, observaciones, resultado, finalizado, lecturas, pasos,
                estadoActivo);
        reporte.causa = causa;
        reporte.repuestos = repuestos;
        if (patrones != null) {
            reporte.patrones.addAll(patrones);
        }
        reporte.ingresoFisico = ingresoFisico;
        reporte.ingresoOperativo = ingresoOperativo;
        if (accesorios != null) {
            reporte.accesorios.addAll(accesorios);
        }
        reporte.recibe = recibe;
        reporte.documento = documento;
        reporte.documentoTardio = documentoTardio;
        reporte.firmaRecibe = firmaRecibe;
        reporte.idRecibe = idRecibe;
        reporte.calibracion = calibracion;

        return reporte;
    }

    // ---------------------------------------------------------------------------
    // El cuerpo del reporte: RF-15
    // ---------------------------------------------------------------------------

    /**
     * Registra o corrige la información técnica del reporte.
     *
     * <p><b>Un nulo deja el campo como está y un texto en blanco lo borra</b>, que son dos cosas
     * distintas y las dos hacen falta: el formulario manda solo lo que se tocó, y un campo que se
     * escribió por error tiene que poder vaciarse. La misma distinción no existe para el resultado,
     * que es una enumeración: ahí un nulo solo puede significar «no lo cambies». Quitar un resultado
     * puesto por error no está previsto, y tampoco hace falta, porque cerrar exige uno.
     *
     * <p>Un cambio que no cambia nada no emite evento.
     */
    public void fill(
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            ServiceResult resultado) {

        fill(fallaReportada, diagnostico, procedimientos, observaciones, null, null, resultado);
    }

    /**
     * Lo mismo, con la causa y los repuestos de un correctivo (V24, 2026-10-14). Mismas reglas: un nulo
     * no cambia nada y un blanco borra.
     */
    public void fill(
            String fallaReportada,
            String diagnostico,
            String procedimientos,
            String observaciones,
            String causa,
            String repuestos,
            ServiceResult resultado) {

        exigirModificable("llenar el reporte");

        boolean cambio = false;

        if (fallaReportada != null && !Objects.equals(normalizar(fallaReportada), this.fallaReportada)) {
            this.fallaReportada = normalizar(fallaReportada);
            cambio = true;
        }
        if (diagnostico != null && !Objects.equals(normalizar(diagnostico), this.diagnostico)) {
            this.diagnostico = normalizar(diagnostico);
            cambio = true;
        }
        if (procedimientos != null && !Objects.equals(normalizar(procedimientos), this.procedimientos)) {
            this.procedimientos = normalizar(procedimientos);
            cambio = true;
        }
        if (observaciones != null && !Objects.equals(normalizar(observaciones), this.observaciones)) {
            this.observaciones = normalizar(observaciones);
            cambio = true;
        }
        if (causa != null && !Objects.equals(normalizar(causa), this.causa)) {
            this.causa = normalizar(causa);
            cambio = true;
        }
        if (repuestos != null && !Objects.equals(normalizar(repuestos), this.repuestos)) {
            this.repuestos = normalizar(repuestos);
            cambio = true;
        }
        if (resultado != null && resultado != this.resultado) {
            this.resultado = resultado;
            cambio = true;
        }

        if (cambio) {
            registerEvent(new ServiceReportFilledEvent(
                    metadataFor(ServiceReportFilledEvent.TYPE), payload()));
        }
    }

    // ---------------------------------------------------------------------------
    // La recepción y la entrega: V31
    // ---------------------------------------------------------------------------

    /**
     * Registra cómo llegó el equipo: las dos verificaciones al ingreso y sus accesorios, que sustituyen a
     * los que hubiera (V31). Van juntos porque se miran juntos, al recibir el equipo y antes de tocarlo.
     *
     * <p>Las dos verificaciones son obligatorias —son las dos filas fijas del informe— y los accesorios
     * pueden ser ninguno: muchos equipos llegan solos. Los anteriores se retiran, no se borran.
     * Registrar exactamente lo mismo no emite evento.
     */
    public void recordIntake(IntakeCheck fisico, IntakeCheck operativo, Collection<ReportAccessory> accesorios) {
        exigirModificable("registrar como llego el equipo");

        if (fisico == null || operativo == null) {
            throw new IllegalArgumentException(
                    "Hay que registrar las dos verificaciones al ingreso: estructura fisica y estado operativo");
        }

        List<ReportAccessory> nuevos = accesorios == null ? List.of() : List.copyOf(accesorios);
        if (nuevos.stream().map(ReportAccessory::orden).distinct().count() != nuevos.size()) {
            throw new IllegalArgumentException("Dos accesorios no pueden tener el mismo orden");
        }

        if (fisico.equals(ingresoFisico) && operativo.equals(ingresoOperativo) && mismosAccesorios(nuevos)) {
            return;
        }

        this.ingresoFisico = fisico;
        this.ingresoOperativo = operativo;
        this.accesorios.replaceAll(accesorio -> accesorio.estadoActivo() ? accesorio.deactivated() : accesorio);
        this.accesorios.addAll(nuevos);

        registerEvent(new ServiceReportIntakeRecordedEvent(
                metadataFor(ServiceReportIntakeRecordedEvent.TYPE), payload()));
    }

    /** Todos los accesorios, retirados incluidos, como copia inmutable. */
    public List<ReportAccessory> getAccesorios() {
        return List.copyOf(accesorios);
    }

    /** Los accesorios que valen hoy, en su orden. */
    public List<ReportAccessory> accesoriosActivos() {
        return accesorios.stream()
                .filter(ReportAccessory::estadoActivo)
                .sorted((a, b) -> Integer.compare(a.orden(), b.orden()))
                .toList();
    }

    /**
     * Registra quién recibió el equipo, o lo corrige; con nulo lo borra (V31). Decirlo otra vez igual no
     * emite evento. Después de firmar ya no se cambia: el nombre es el de quien firmó.
     */
    public void recordHandover(Handover recibe) {
        exigirModificable("registrar quien recibe");
        if (firmaRecibe != null) {
            throw new IllegalStateException(
                    "Quien recibe ya firmo: cambiar su nombre dejaria la firma de otra persona");
        }

        if (Objects.equals(recibe, this.recibe)) {
            return;
        }

        this.recibe = recibe;
        registerEvent(new ServiceReportHandedOverEvent(
                metadataFor(ServiceReportHandedOverEvent.TYPE), payload()));
    }

    private boolean mismosAccesorios(List<ReportAccessory> pedidos) {
        List<ReportAccessory> activos = accesoriosActivos();

        return activos.size() == pedidos.size()
                && pedidos.stream().allMatch(pedido -> activos.stream().anyMatch(pedido::diceLoMismoQue));
    }

    // ---------------------------------------------------------------------------
    // La verificación metrológica: el resultado de medir
    // ---------------------------------------------------------------------------

    /**
     * Registra las lecturas de la verificación, sustituyendo las que hubiera.
     *
     * <p>Se sustituyen todas en vez de añadirse de una en una porque una verificación se toma y se
     * revisa como una tabla: el ingeniero corrige una celda y manda la tabla entera. Las anteriores se
     * retiran, no se borran. Registrar exactamente las mismas no emite evento.
     *
     * <p>Se rechazan dos lecturas que ocupen el mismo sitio —el mismo punto y el mismo número—, que es
     * lo mismo que impide el índice único de la tabla. Y se rechaza recibir la lista vacía: vaciar una
     * verificación no es registrarla, y si lo que se quiere es que no haya lecturas, el reporte nunca
     * debió registrarlas.
     */
    public void recordVerification(Collection<VerificationReading> lecturas) {
        exigirModificable("registrar la verificacion");
        exigirSinCalibracion("registrar lecturas de verificación");

        List<VerificationReading> nuevas = validarLecturas(lecturas);

        if (mismasLecturas(nuevas)) {
            // Un cambio que no cambia nada no emite evento.
            return;
        }

        this.lecturas.replaceAll(lectura -> lectura.estadoActivo() ? lectura.deactivated() : lectura);
        this.lecturas.addAll(nuevas);

        registerEvent(new ServiceReportVerifiedEvent(
                metadataFor(ServiceReportVerifiedEvent.TYPE), payload()));
    }

    /**
     * Pone un patrón en una verificación del reporte (V30). Si estaba y se quitó, lo reactiva; ponerlo otra
     * vez cuando ya está no emite evento. Su ficha no se guarda aquí desde V51: en un borrador se lee del
     * catálogo —renovar un certificado a mitad de servicio se ve sin volver a elegirlo—, y al cerrar queda
     * en el documento.
     *
     * <p>Que la verificación sea del tipo de este equipo lo comprueba el servicio, que es quien sabe el
     * tipo. Y aquí no se comprueba que esté vigente, a propósito: se comprueba al cerrar, contra el día
     * del cierre, que es el del servicio. Un patrón vigente al elegirlo puede vencer antes de que el
     * reporte se cierre, y al revés no importa.
     */
    public void useReferenceStandard(UUID idVerificacion, UUID idEquipoPatron) {
        ponerPatron(idVerificacion, idEquipoPatron, false, "elegir un patron");
    }

    /**
     * Recibe un patrón de la orden (V60): queda marcado {@code desdeOrden}. Si la verificación ya lo tiene,
     * puesto a mano o por la orden, no hace nada: lo que el ingeniero puso no cambia de dueño.
     */
    public void receiveFromWorkOrder(UUID idVerificacion, UUID idEquipoPatron) {
        ponerPatron(idVerificacion, idEquipoPatron, true, "recibir un patron de la orden");
    }

    /**
     * Devuelve a la orden un patrón que vino de ella: lo quita si llegó por la orden y sigue puesto. Uno
     * puesto a mano se queda, aunque sea el mismo patrón.
     */
    public void withdrawFromWorkOrder(UUID idVerificacion, UUID idEquipoPatron) {
        exigirModificable("quitar un patron de la orden");

        int indice = indiceDe(idVerificacion, idEquipoPatron);

        if (indice < 0 || !patrones.get(indice).estadoActivo() || !patrones.get(indice).desdeOrden()) {
            return;
        }

        patrones.set(indice, patrones.get(indice).deactivated());
        registerEvent(new ServiceReportStandardRemovedEvent(
                metadataFor(ServiceReportStandardRemovedEvent.TYPE), payload()));
    }

    private void ponerPatron(UUID idVerificacion, UUID idEquipoPatron, boolean porLaOrden, String accion) {
        exigirModificable(accion);
        exigirSinCalibracion(accion);

        if (idVerificacion == null) {
            throw new IllegalArgumentException("Hay que decir en que verificacion se uso el patron");
        }
        if (idEquipoPatron == null) {
            throw new IllegalArgumentException("Hay que decir que patron se uso");
        }

        int indice = indiceDe(idVerificacion, idEquipoPatron);

        if (indice < 0) {
            patrones.add(VerificationStandard.of(idVerificacion, idEquipoPatron, porLaOrden));
        } else {
            VerificationStandard actual = patrones.get(indice);
            if (actual.estadoActivo()) {
                return;
            }
            patrones.set(indice, actual.reactivated(porLaOrden));
        }

        registerEvent(new ServiceReportStandardChosenEvent(
                metadataFor(ServiceReportStandardChosenEvent.TYPE), payload()));
    }

    /**
     * Quita un patrón de una verificación: lo retira, no lo borra. Quitar uno que no está no hace nada,
     * como retirar dos veces.
     */
    public void removeReferenceStandard(UUID idVerificacion, UUID idPatron) {
        exigirModificable("quitar un patron");

        int indice = indiceDe(idVerificacion, idPatron);

        if (indice < 0 || !patrones.get(indice).estadoActivo()) {
            return;
        }

        patrones.set(indice, patrones.get(indice).deactivated());
        registerEvent(new ServiceReportStandardRemovedEvent(
                metadataFor(ServiceReportStandardRemovedEvent.TYPE), payload()));
    }

    /** Todos los patrones de todas las verificaciones, retirados incluidos, como copia inmutable. */
    public List<VerificationStandard> getPatrones() {
        return List.copyOf(patrones);
    }

    /** Los patrones que valen hoy, en el orden en que se pusieron. */
    public List<VerificationStandard> patronesActivos() {
        return patrones.stream().filter(VerificationStandard::estadoActivo).toList();
    }

    /** Todas las lecturas, retiradas incluidas, como copia inmutable. */
    public List<VerificationReading> getLecturas() {
        return Collections.unmodifiableList(new ArrayList<>(lecturas));
    }

    /**
     * Las lecturas que valen hoy, en el orden en que se registraron.
     *
     * <p>No se ordenan por punto: aquí solo consta su identificador, y el valor por el que tendría
     * sentido ordenarlas —50, 100, 150 mmHg— vive en el tipo de equipo. Ordenar por él es tarea de
     * quien tiene los puntos delante.
     */
    public List<VerificationReading> lecturasActivas() {
        return lecturas.stream().filter(VerificationReading::estadoActivo).toList();
    }


    // ---------------------------------------------------------------------------
    // La calibración: condiciones, patrones y lecturas por parámetro (lote 2, 2026-12-10)
    // ---------------------------------------------------------------------------

    /**
     * Registra las condiciones ambientales de la calibración, o las corrige. <b>Entra en modo calibración</b>:
     * un reporte que ya tiene lecturas o patrones de verificación no puede tenerla, porque el informe
     * imprimiría las dos cosas y ninguna sería la verdad. Decirlo igual otra vez no emite evento.
     *
     * <p>Cada valor es opcional aquí —se toman en momentos distintos—; al cerrar se exigen cuatro.
     */
    public void recordConditions(AmbientConditions condiciones) {
        exigirModificable("registrar las condiciones ambientales");
        Objects.requireNonNull(condiciones, "Hacen falta las condiciones ambientales");
        CalibrationRecord actual = seccionDeCalibracion();

        if (condiciones.equals(actual.condiciones())) {
            // Entrar en modo calibración sin decir nada tampoco es un cambio.
            return;
        }

        this.calibracion = actual.con(condiciones);
        registerEvent(new ServiceReportConditionsRecordedEvent(
                metadataFor(ServiceReportConditionsRecordedEvent.TYPE), payload()));
    }

    /**
     * Registra la resolución del equipo y las lecturas de un parámetro, sustituyendo las que hubiera
     * (decidido el 2026-12-10: la tabla se manda entera, como la de una verificación). Los patrones del
     * parámetro no se tocan, salvo los que se copiaron en otra unidad: si la unidad del parámetro cambió, esos se
     * sueltan y hay que elegirlos otra vez. Dejar lo mismo no emite evento.
     *
     * <p>La resolución siempre; los puntos, opcionales (decidido el 2026-12-11): sin ellos se vacía la tabla —se
     * borran todas las lecturas del parámetro, también las del patrón, y se guarda solo la resolución—, que es como
     * se anota antes de medir y como se vacía una tabla tomada mal. Sin resolución no se registra nada, ni con
     * puntos ni sin ellos.
     *
     * <p>Que el parámetro, sus puntos y el número de lecturas sean los de la plantilla lo comprueba el
     * servicio, que es quien la tiene delante.
     */
    public void recordCalibration(UUID idParametro, UUID idUnidad, BigDecimal resolucion, List<PointRecord> puntos) {
        exigirModificable("registrar las lecturas de calibración");
        if (resolucion == null) {
            throw new IllegalArgumentException(
                    "La resolución del equipo es obligatoria para registrar un parámetro de calibración");
        }
        CalibrationRecord actual = seccionDeCalibracion();
        ParameterRecord anterior = actual.parametro(idParametro)
                .orElse(new ParameterRecord(idParametro, idUnidad, null, List.of(), List.of()));

        // Si la plantilla cambio la unidad del parametro, lo copiado en la unidad vieja ya no vale: una U en kPa no es
        // una U en mmHg. Se sueltan y hay que elegir el patron otra vez; los que ya estaban en la unidad nueva se quedan.
        List<CalibrationStandardCopy> patrones = anterior.patrones().stream()
                .filter(copia -> copia.idUnidad().equals(idUnidad))
                .toList();
        // Sin puntos la tabla queda vacía: ParameterRecord lleva una lista nula a una vacía.
        ParameterRecord nuevo = new ParameterRecord(idParametro, idUnidad, resolucion, patrones, puntos);
        if (nuevo.diceLoMismoQue(anterior)) {
            return;
        }

        this.calibracion = actual.con(nuevo);
        registerEvent(new ServiceReportParameterCalibratedEvent(
                metadataFor(ServiceReportParameterCalibratedEvent.TYPE), payload()));
    }

    /**
     * Pone un patrón en un parámetro de calibración, con su ficha y su incertidumbre copiadas (D1). Si ya
     * estaba, <b>refresca la copia</b>: elegirlo otra vez es la forma de tomar la del certificado renovado.
     * Dejarlo exactamente igual no emite evento. Quien lo pone a mano lo reclama: si venía de la orden, deja
     * de ser de la orden.
     *
     * <p>Que el patrón esté activo y sea de los que el parámetro admite lo comprueba el servicio, que lo
     * consulta al catálogo. Y la vigencia se comprueba al cerrar, contra el día del servicio, como con una
     * verificación.
     */
    public void useCalibrationStandard(UUID idParametro, UUID idUnidad, CalibrationStandardCopy copia) {
        exigirModificable("elegir un patrón de calibración");
        ponerPatronDeCalibracion(idParametro, idUnidad, Objects.requireNonNull(copia, "Hace falta la copia del patrón"),
                false);
    }

    /**
     * Recibe un patrón de la orden en un parámetro de calibración: llega marcado {@code desdeOrden}. Si el
     * parámetro ya lo tiene, puesto a mano o por la orden, no hace nada: lo que el ingeniero puso no cambia
     * de dueño ni se refresca solo.
     */
    public void receiveCalibrationStandardFromWorkOrder(UUID idParametro, UUID idUnidad, CalibrationStandardCopy copia) {
        exigirModificable("recibir un patrón de calibración de la orden");
        Objects.requireNonNull(copia, "Hace falta la copia del patrón");

        if (calibracion != null && calibracion.parametro(idParametro).flatMap(p -> p.patron(copia.id()))
                .filter(existente -> existente.idUnidad().equals(copia.idUnidad())).isPresent()) {
            return;
        }

        ponerPatronDeCalibracion(idParametro, idUnidad, copia, true);
    }

    /**
     * Quita un patrón de un parámetro de calibración. Los puntos que lo citaban se quedan sin patrón. Quitar
     * uno que no está no hace nada.
     */
    public void removeCalibrationStandard(UUID idParametro, UUID idEquipoPatron) {
        exigirModificable("quitar un patrón de calibración");
        quitarPatronDeCalibracion(idParametro, idEquipoPatron, false);
    }

    /** Devuelve a la orden un patrón que vino de ella: lo quita solo si llegó por la orden. */
    public void withdrawCalibrationStandardFromWorkOrder(UUID idParametro, UUID idEquipoPatron) {
        exigirModificable("quitar un patrón de calibración de la orden");
        quitarPatronDeCalibracion(idParametro, idEquipoPatron, true);
    }

    private void ponerPatronDeCalibracion(
            UUID idParametro, UUID idUnidad, CalibrationStandardCopy copia, boolean porLaOrden) {
        CalibrationRecord actual = seccionDeCalibracion();
        ParameterRecord anterior = actual.parametro(idParametro)
                .orElse(new ParameterRecord(idParametro, idUnidad, null, List.of(), List.of()));
        CalibrationStandardCopy nueva = porLaOrden ? copia.desdeLaOrden() : copia.puestaAMano();

        // Lo copiado en otra unidad no entra al presupuesto del parametro: se suelta al poner uno en la unidad de hoy.
        List<CalibrationStandardCopy> patrones = new ArrayList<>(anterior.patrones());
        patrones.removeIf(existente -> existente.id().equals(nueva.id())
                || !existente.idUnidad().equals(nueva.idUnidad()));
        patrones.add(nueva);

        // El registro dice la unidad de lo que se midio: con lecturas o resolucion de antes de que la plantilla
        // cambiara de unidad sigue diciendo la vieja, y asi el reporte sabe que estan obsoletas. Sin nada medido no
        // hay unidad vieja que conservar, y adopta la de hoy.
        UUID unidadDelRegistro = anterior.puntos().isEmpty() && anterior.resolucion() == null
                ? nueva.idUnidad()
                : anterior.idUnidad();
        ParameterRecord nuevo = new ParameterRecord(idParametro, unidadDelRegistro, anterior.resolucion(), patrones,
                anterior.puntos());
        if (nuevo.diceLoMismoQue(anterior)) {
            return;
        }

        this.calibracion = actual.con(nuevo);
        registerEvent(new ServiceReportStandardChosenEvent(
                metadataFor(ServiceReportStandardChosenEvent.TYPE), payload()));
    }

    private void quitarPatronDeCalibracion(UUID idParametro, UUID idEquipoPatron, boolean soloDeLaOrden) {
        if (calibracion == null) {
            return;
        }
        ParameterRecord anterior = calibracion.parametro(idParametro).orElse(null);
        if (anterior == null) {
            return;
        }
        CalibrationStandardCopy patron = anterior.patron(idEquipoPatron).orElse(null);
        if (patron == null || (soloDeLaOrden && !patron.desdeOrden())) {
            return;
        }

        List<CalibrationStandardCopy> restantes = new ArrayList<>(anterior.patrones());
        restantes.remove(patron);

        this.calibracion = calibracion.con(anterior.conPatrones(restantes));
        registerEvent(new ServiceReportStandardRemovedEvent(
                metadataFor(ServiceReportStandardRemovedEvent.TYPE), payload()));
    }

    /**
     * La sección de calibración, creándola si el reporte todavía no la tenía. Solo se puede entrar en modo
     * calibración sin lecturas ni patrones de verificación vigentes.
     */
    private CalibrationRecord seccionDeCalibracion() {
        if (calibracion != null) {
            return calibracion;
        }
        if (!lecturasActivas().isEmpty() || !patronesActivos().isEmpty()) {
            throw new IllegalStateException("Este reporte ya tiene lecturas o patrones de verificación: no se"
                    + " mezcla con una calibración. Para calibrar hay que quitarlos antes");
        }

        return CalibrationRecord.empty();
    }

    private void exigirSinCalibracion(String accion) {
        if (calibracion != null) {
            throw new IllegalStateException("No se puede " + accion + " en un reporte de calibración: sus lecturas"
                    + " son las de los parámetros de la plantilla");
        }
    }

    /** Si el reporte ya tiene su sección de calibración. */
    public boolean esDeCalibracion() {
        return calibracion != null;
    }

    /**
     * El día en que se cerró, en la zona de la empresa: contra él se juzgan los certificados de sus patrones, porque
     * un certificado que venció después no estaba vencido el día del servicio. Una sola regla para quien congela un
     * informe tarde y para quien recalcula una calibración de la versión 3 del documento (2026-12-11).
     *
     * @param siFalta el día que se toma si no tiene fecha de cierre —un borrador, o un cerrado de antes de que se
     *     guardara—: el de hoy, para quien llama
     */
    public LocalDate diaDelCierre(LocalDate siFalta) {
        return finalizado == null ? siFalta : finalizado.toLocalDate();
    }

    // ---------------------------------------------------------------------------
    // Los pasos del protocolo: RF-13
    // ---------------------------------------------------------------------------

    /** Los pasos del protocolo, en el orden en que se abrieron, como copia inmutable. Su posición la dice el catálogo o el documento. */
    public List<ReportStep> getPasos() {
        return List.copyOf(pasos);
    }

    /**
     * Marca un paso: hecho, no aplica —con nota que diga por qué— o de vuelta a pendiente.
     *
     * <p>De uno en uno y no la lista entera, porque en pantalla cada casilla se guarda al pulsarla. Un
     * cambio que no cambia nada no emite evento.
     */
    public void markStep(UUID idProtocolo, StepState estado, String nota) {
        exigirModificable("marcar un paso del protocolo");

        int indice = -1;
        for (int i = 0; i < pasos.size(); i++) {
            if (pasos.get(i).idProtocolo().equals(idProtocolo)) {
                indice = i;
            }
        }
        if (indice < 0) {
            throw new IllegalArgumentException("Este reporte no tiene un paso del protocolo " + idProtocolo);
        }

        ReportStep marcado = pasos.get(indice).marked(estado, nota);

        if (marcado.equals(pasos.get(indice))) {
            return;
        }

        pasos.set(indice, marcado);
        registerEvent(new ServiceReportStepMarkedEvent(
                metadataFor(ServiceReportStepMarkedEvent.TYPE), payload()));
    }

    /**
     * Lo que se hizo, corto, para el historial de la hoja de vida del equipo.
     *
     * <p>Decidido por el usuario el 2026-12-03: una frase con el tipo de servicio —«Mantenimiento
     * preventivo»—, «y verificación metrológica» si hubo lecturas y «bajo protocolo» si se hizo algún paso,
     * y detrás, como antes, lo escrito a mano y los repuestos. Hasta entonces, desde el 2026-10-10, la línea
     * enumeraba los pasos hechos uno a uno, y la columna se llenaba con el protocolo entero. El reporte
     * conserva el detalle.
     *
     * <p>La frase sale del documento, que dice el tipo de servicio de la orden: un borrador no tiene
     * documento, y su descripción es solo lo escrito.
     *
     * <p>Las partes van separadas por un punto medio (2026-12-05, pedido por el usuario): «Mantenimiento
     * preventivo bajo protocolo · Cambio de fusible · Repuestos: Fusible 2 A». Hasta entonces lo escrito
     * entraba tras «. Además:» y los repuestos se pegaban detrás sin separador. Como el historial se compone
     * al pedirlo, los reportes cerrados antes también salen así.
     */
    public String descripcionDelServicio() {
        List<String> partes = new ArrayList<>();
        if (documento != null) {
            partes.add(fraseDelServicio());
        }
        if (procedimientos != null) {
            partes.add(procedimientos);
        }
        // Los repuestos cambiados se dicen en la hoja de vida: es lo que alguien busca cuando vuelve a
        // fallar la misma pieza. Desde V24.
        if (repuestos != null) {
            partes.add("Repuestos: " + repuestos);
        }

        String descripcion = partes.isEmpty() ? null : String.join(" · ", partes);
        if (descripcion == null || descripcion.length() <= LARGO_DESCRIPCION_DEL_SERVICIO) {
            return descripcion;
        }

        return descripcion.substring(0, LARGO_DESCRIPCION_DEL_SERVICIO - 1) + "…";
    }

    /** «Mantenimiento preventivo y verificación metrológica bajo protocolo». */
    private String fraseDelServicio() {
        String tipo = documento.orden().tipoServicio();
        String frase = switch (tipo == null ? "" : tipo) {
            case "PREVENTIVO" -> "Mantenimiento preventivo";
            case "CORRECTIVO" -> "Mantenimiento correctivo";
            case "CALIBRACION" -> "Calibración";
            default -> "Servicio técnico";
        };
        if (!lecturasActivas().isEmpty()) {
            frase += " y verificación metrológica";
        }
        if (pasos.stream().anyMatch(paso -> paso.estado() == StepState.HECHO)) {
            frase += " bajo protocolo";
        }

        return frase;
    }

    // ---------------------------------------------------------------------------
    // Ciclo de vida
    // ---------------------------------------------------------------------------

    /**
     * Cierra el reporte. Desde aquí ya no cambia, y el informe tampoco: el documento que recibe es lo que
     * imprime de la orden, el cliente, el equipo y la empresa, compuesto por el servicio en ese momento
     * (2026-10-17). Sin él no se cierra.
     *
     * <p>Exige procedimientos y resultado: qué se hizo y cómo quedó el equipo. Sin lo primero el
     * reporte no cuenta nada, y sin lo segundo no se puede anotar en la hoja de vida ni disparar una
     * alerta. Es la misma pareja que exige el {@code CHECK} de cierre en V9, y está en los dos sitios a
     * propósito: el dominio da el mensaje y la base garantiza que nadie lo esquive por SQL.
     *
     * <p>Exige también las dos verificaciones al ingreso (decidido el 2026-10-16, con el diseño único del
     * informe). <b>Esta solo vive aquí</b>, sin {@code CHECK}: los reportes cerrados antes de V31 no las
     * tienen, y un {@code CHECK} —aun {@code NOT VALID}— se comprueba en todo {@code UPDATE}, de modo que
     * impediría retirarlos, que es la única salida de un reporte cerrado con un error. Quién recibe el
     * equipo no se exige, también por decisión del usuario: el informe deja su firma a mano.
     *
     * <p><b>Lo que no se comprueba aquí:</b> que un equipo verificable traiga sus lecturas. Saber si el
     * tipo de ese equipo se verifica exige consultar el módulo de equipos, y eso es del servicio.
     *
     * <p><b>El instante lo pone quien llama</b>, con el reloj de la aplicación: la zona es la de la empresa y no la
     * del servidor. De ahí salen el día contra el que se comprueban los certificados de los patrones y la fecha de
     * cierre. No hay una variante sin él, para que ningún cierre vuelva a tomar la hora del servidor.
     *
     * @param ahora el momento del cierre
     */
    public void finish(ReportDocument documento, LocalDateTime ahora) {
        Objects.requireNonNull(ahora, "Cerrar exige el momento del cierre");
        exigirModificable("cerrar el reporte");
        Objects.requireNonNull(documento, "Cerrar congela el informe: hace falta su documento");

        // Con pasos, lo que se hizo lo dicen ellos y el texto es trabajo adicional, opcional. Sin pasos,
        // el texto es lo unico que cuenta que se hizo. Desde V22; antes se exigia siempre.
        long pendientes = pasos.stream().filter(paso -> !paso.marcado()).count();

        if (pendientes > 0) {
            throw new IllegalStateException("No se puede cerrar un reporte con " + pendientes
                    + (pendientes == 1 ? " paso" : " pasos") + " del protocolo sin marcar");
        }
        if (pasos.isEmpty() && procedimientos == null) {
            throw new IllegalStateException(
                    "No se puede cerrar un reporte sin procedimientos: es lo que se hizo");
        }
        if (resultado == null) {
            throw new IllegalStateException(
                    "No se puede cerrar un reporte sin resultado: es como quedo el equipo, y de ahi"
                            + " cuelgan la hoja de vida y las alertas");
        }
        if (ingresoFisico == null || ingresoOperativo == null) {
            throw new IllegalStateException(
                    "No se puede cerrar un reporte sin las verificaciones al ingreso: son como llego el"
                            + " equipo, y sin ellas el informe no dice de donde se partio");
        }

        exigirPatrones(ahora.toLocalDate(), documento);
        exigirPatronesDeCalibracion(ahora.toLocalDate(), documento);

        this.estado = ReportState.FINALIZADO;
        this.finalizado = ahora;
        this.documento = documento;
        registerEvent(new ServiceReportFinishedEvent(
                metadataFor(ServiceReportFinishedEvent.TYPE), payload()));
    }

    // Aqui vivia finishCorrective, que exigia la falla reportada y el diagnostico para cerrar un
    // correctivo (2026-10-14). Se retiro el 2026-10-27, pedido por el usuario: los dos campos siguen en
    // el reporte y se imprimen si se llenan, pero no impiden cerrar. Un correctivo se cierra con lo de
    // todo reporte.

    /**
     * Congela el documento de un reporte que se cerró antes de que el informe se congelara (V37,
     * 2026-10-17), con los datos de hoy, y lo marca como tardío para que se sepa. Una sola vez: uno que
     * ya tiene documento no se toca. No es un hecho del dominio —el reporte no cambia—, y no emite evento.
     */
    public void freezeLate(ReportDocument documento) {
        Objects.requireNonNull(documento, "Congelar exige el documento");
        if (estado != ReportState.FINALIZADO) {
            throw new IllegalStateException("Solo se congela tarde un reporte cerrado: un borrador se congela al cerrar");
        }
        if (this.documento != null) {
            throw new IllegalStateException("Este reporte ya tiene su informe congelado");
        }

        this.documento = documento;
        this.documentoTardio = true;
    }

    /**
     * Quien recibe el servicio firma el recibido (V39, RF-18): su nombre y la huella de la firma que dibujó.
     *
     * <p><b>Es lo único que se añade a un reporte cerrado</b>, decidido por el usuario: muchas veces el
     * equipo se entrega después del cierre. Por eso no pasa por {@link #exigirModificable}, y por eso trae
     * quién firma —un reporte cerrado ya no admite {@link #recordHandover}—. Lo que firma quien recibe es
     * el recibido, no el contenido técnico, y ese sigue sin tocarse.
     *
     * <p>Una sola vez: firmado, no se cambia, ni la firma ni quién la puso. Un reporte retirado no se firma.
     */
    public void signReceipt(Handover recibe, String huellaFirma, LocalDateTime cuando) {
        Objects.requireNonNull(recibe, "Una firma sin nombre no dice quien firmo");
        if (!estadoActivo) {
            throw new IllegalStateException("No se puede firmar el recibido de un reporte retirado");
        }
        if (firmaRecibe != null) {
            throw new IllegalStateException("Este reporte ya tiene la firma de quien recibe, del " + firmaRecibe.firmada());
        }

        this.recibe = recibe;
        this.firmaRecibe = new ReceiptSignature(huellaFirma, cuando);
        registerEvent(new ServiceReportReceiptSignedEvent(
                metadataFor(ServiceReportReceiptSignedEvent.TYPE), payload()));
    }

    /**
     * Firma el recibido una persona registrada (V55): el supervisor del cliente que recibe y aprueba a la
     * vez. Las mismas reglas que {@link #signReceipt}; lo que cambia es que no se copia su nombre, y lo que
     * hubiera escrito como quien recibe se descarta, porque quien firma es ella.
     */
    public void signReceiptAs(UUID idPersona, String huellaFirma, LocalDateTime cuando) {
        Objects.requireNonNull(idPersona, "Una firma sin persona no dice quien firmo");
        if (!estadoActivo) {
            throw new IllegalStateException("No se puede firmar el recibido de un reporte retirado");
        }
        if (firmaRecibe != null) {
            throw new IllegalStateException("Este reporte ya tiene la firma de quien recibe, del " + firmaRecibe.firmada());
        }

        this.recibe = null;
        this.idRecibe = idPersona;
        this.firmaRecibe = new ReceiptSignature(huellaFirma, cuando);
        registerEvent(new ServiceReportReceiptSignedEvent(
                metadataFor(ServiceReportReceiptSignedEvent.TYPE), payload()));
    }

    /** Si quien recibe ya firmó. */
    public boolean firmadoPorQuienRecibe() {
        return firmaRecibe != null;
    }

    /**
     * Retira el reporte sin borrarlo. Retirarlo dos veces no emite dos eventos.
     *
     * <p>Se permite retirar incluso uno cerrado, y es la única salida que tiene un reporte cerrado con
     * un error: se retira y se abre otro. Retirar no reescribe lo que ocurrió, solo lo saca del
     * listado; la fila se queda.
     */
    public void deactivate() {
        if (!estadoActivo) {
            return;
        }

        this.estadoActivo = false;
        registerEvent(new ServiceReportDeactivatedEvent(
                metadataFor(ServiceReportDeactivatedEvent.TYPE), payload()));
    }

    // ---------------------------------------------------------------------------

    @Override
    protected String aggregateType() {
        return "ServiceReport";
    }

    @Override
    protected String aggregateId() {
        return id.toString();
    }

    private ServiceReportPayload payload() {
        return new ServiceReportPayload(
                idOrdenTrabajo, idEquipoCliente, estado, resultado, finalizado);
    }

    /**
     * Los patrones, al cerrar (V27; por verificación desde V30). Cada verificación con lecturas dice
     * contra qué patrón se tomaron, porque unas lecturas sin patrón no dicen contra qué se compararon. Y
     * ninguno puede tener el certificado vencido el día del servicio, tenga lecturas su verificación o
     * no: el informe los imprime todos, y uno vencido no certifica nada.
     *
     * <p>El vencimiento sale del documento que se congela (V51), que lo leyó del catálogo al cerrar: un
     * patrón elegido vencido y renovado en el catálogo después cierra sin volver a elegirlo.
     */
    private void exigirPatrones(LocalDate dia, ReportDocument documento) {
        List<VerificationStandard> activos = patronesActivos();
        Set<UUID> medidas = new LinkedHashSet<>();
        lecturasActivas().forEach(lectura -> medidas.add(lectura.idVerificacion()));

        for (UUID verificacion : medidas) {
            if (activos.stream().noneMatch(usado -> usado.idVerificacion().equals(verificacion))) {
                throw new IllegalStateException("No se puede cerrar el reporte: la verificacion " + verificacion
                        + " tiene lecturas y no dice contra que patron se tomaron");
            }
        }
        for (VerificationStandard usado : activos) {
            UsedReferenceStandard patron = documento.patron(usado.idVerificacion(), usado.idEquipoPatron())
                    .orElseThrow(() -> new IllegalStateException("El documento del cierre no trae la ficha del"
                            + " patron " + usado.idEquipoPatron() + ": no se puede saber si estaba vigente"));
            if (!patron.vigenteEl(dia)) {
                throw new IllegalStateException("No se puede cerrar el reporte: el certificado del patron "
                        + patron.nombre() + " (" + patron.certificado() + ") venció el " + patron.vencimiento());
            }
        }
    }

    /**
     * Ningún patrón de una calibración puede tener el certificado vencido el día del servicio, tenga lecturas su
     * parámetro o no: el informe los imprime todos, y uno vencido no certifica nada. Se comprueba sobre la copia
     * que el reporte guardó al elegirlo —con la ficha de ese día—, porque es la que el informe va a imprimir: un
     * patrón renovado en el catálogo después se elige otra vez para refrescarla. Solo cuentan los parámetros que la
     * plantilla congelada en el documento todavía tiene.
     */
    private void exigirPatronesDeCalibracion(LocalDate dia, ReportDocument documento) {
        if (calibracion == null) {
            return;
        }

        for (ParameterRecord parametro : calibracion.parametros()) {
            // Un parametro que la plantilla ya no tiene no se imprime ni se calcula: sus patrones no impiden cerrar.
            if (documento.calibracion() != null && documento.calibracion().parametro(parametro.idParametro()).isEmpty()) {
                continue;
            }
            for (CalibrationStandardCopy patron : parametro.patrones()) {
                if (!patron.vigenteEl(dia)) {
                    throw new IllegalStateException("No se puede cerrar el reporte: el certificado del patrón "
                            + patron.nombre() + " (" + patron.certificado() + ") venció el " + patron.vencimiento());
                }
            }
        }
    }

    private int indiceDe(UUID idVerificacion, UUID idPatron) {
        for (int i = 0; i < patrones.size(); i++) {
            if (patrones.get(i).ocupa(idVerificacion, idPatron)) {
                return i;
            }
        }

        return -1;
    }

    /** Si las lecturas que se piden son exactamente las que ya están activas. */
    private boolean mismasLecturas(List<VerificationReading> pedidas) {
        List<VerificationReading> activas = lecturasActivas();

        return activas.size() == pedidas.size()
                && pedidas.stream()
                        .allMatch(pedida -> activas.stream().anyMatch(pedida::diceLoMismoQue));
    }

    private static List<VerificationReading> validarLecturas(Collection<VerificationReading> lecturas) {
        if (lecturas == null || lecturas.isEmpty()) {
            throw new IllegalArgumentException(
                    "Registrar una verificacion sin lecturas no es registrar nada");
        }

        List<VerificationReading> pedidas = List.copyOf(lecturas);

        for (int i = 0; i < pedidas.size(); i++) {
            for (int j = i + 1; j < pedidas.size(); j++) {
                if (pedidas.get(i).ocupaElMismoSitioQue(pedidas.get(j))) {
                    throw new IllegalArgumentException(
                            "La lectura numero " + pedidas.get(i).secuencia()
                                    + " del punto " + pedidas.get(i).idPuntoVerificacion()
                                    + " esta registrada dos veces");
                }
            }
        }

        return pedidas;
    }

    /**
     * Un reporte cerrado no se toca, y uno retirado tampoco.
     *
     * <p>Se distinguen las dos negativas porque quien recibe el error necesita saber cuál es: un
     * reporte cerrado se corrige retirándolo y abriendo otro; uno retirado ya no se corrige.
     */
    private void exigirModificable(String accion) {
        if (!estadoActivo) {
            throw new IllegalStateException("No se puede " + accion + " en un reporte retirado");
        }
        if (estado.esFinal()) {
            throw new IllegalStateException("No se puede " + accion + " en un reporte ya cerrado:"
                    + " para corregirlo hay que retirarlo y abrir otro");
        }
    }

    private static String normalizar(String texto) {
        if (texto == null) {
            return null;
        }

        String recortado = texto.trim();

        // El blanco borra: la base no admite la cadena vacia y distinguir "no se reporto falla" de "se
        // reporto una falla en blanco" no tiene sentido en algo que alguien va a leer impreso.
        return recortado.isEmpty() ? null : recortado;
    }

    private static UUID exigir(UUID valor, String campo) {
        if (valor == null) {
            throw new IllegalArgumentException("Un reporte de servicio necesita su " + campo);
        }

        return valor;
    }
}
