package com.malphasos.malphasos.equipment.application.model.lifeSheet;

import com.malphasos.malphasos.equipment.domain.externalIntervention.ExternalIntervention;
import com.malphasos.malphasos.equipment.domain.intervention.Intervention;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionType;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * La hoja de vida de un equipo instalado: el documento compilado que RF-22 describe.
 *
 * <p><b>No es una entidad y no tiene tabla.</b> Es una vista que se arma leyendo datos que ya viven
 * repartidos por la cadena del catálogo y por la organización del cliente, y <b>existe desde que el
 * equipo se registra</b>: un equipo recién dado de alta tiene su hoja de vida completa y su historial
 * en cero. No es que falte la hoja de vida; es que todavía no le han hecho nada.
 *
 * <p>Vive en {@code application/model} y no en {@code domain} por eso mismo: no tiene invariantes que
 * proteger ni comportamiento que ofrecer. Es el resultado de una consulta.
 *
 * <p><b>Las cuatro secciones son las cuatro que enumera el criterio de aceptación de RF-22</b>
 * —identificación, técnica, fabricante y servicio técnico—, en ese orden y con esos nombres, para que
 * el documento y el requisito se puedan leer uno contra el otro sin traducir nada.
 *
 * <p>La cuarta es la única que sale de los reportes, y la única que tiene tabla propia.
 */
public record LifeSheet(
        Identificacion identificacion,
        Tecnica tecnica,
        Fabricante fabricante,
        List<Intervention> servicioTecnico,
        List<ExternalIntervention> externas) {

    public LifeSheet {
        servicioTecnico = List.copyOf(servicioTecnico);
        externas = externas == null ? List.of() : List.copyOf(externas);
    }

    /** Sin intervenciones externas (V61): las hojas que no las piden. */
    public LifeSheet(
            Identificacion identificacion, Tecnica tecnica, Fabricante fabricante, List<Intervention> servicioTecnico) {
        this(identificacion, tecnica, fabricante, servicioTecnico, List.of());
    }

    /**
     * Cuándo toca el próximo mantenimiento (2026-12-05, decidido por el usuario): el último preventivo más la
     * periodicidad de su orden, con la misma regla que el informe. Solo cuentan los de MalphasOS: lo que hizo
     * otra empresa no tiene orden ni periodicidad. Nulo si nunca tuvo un preventivo, o si la orden del último
     * no tenía periodicidad.
     */
    public LocalDate proximoServicio() {
        return servicioTecnico.stream()
                .filter(intervencion -> intervencion.tipoServicio() == InterventionType.PREVENTIVO)
                .max(Comparator.comparing(Intervention::fechaServicio))
                .map(Intervention::proximoServicio)
                .orElse(null);
    }

    /**
     * El historial completo (V61, 2026-11-23): lo de los reportes y lo que hicieron otras empresas, junto y de
     * lo más reciente a lo más antiguo.
     */
    public List<HistoryLine> historial() {
        return HistoryLine.merge(servicioTecnico, externas);
    }

    /** Qué unidad es y de quién, que es lo que la distingue de otra igual. */
    public record Identificacion(
            UUID idEquipoCliente,
            String numeroHojaVida,
            String serie,
            String numeroInventario,
            String codigoInterno,
            String proveedor,
            LocalDate fechaCompra,
            Long valorCompra,
            String cliente,
            String documentoCliente,
            String sede,
            String direccionSede,
            String ciudadSede,
            String areaServicio,
            boolean estadoActivo,
            List<String> responsables,
            List<String> telefonosCliente,
            List<String> correosCliente,
            /** La foto del equipo como {@code data:} URI (V58), o nula si no tiene. */
            String foto) {
    }

    /** Qué es el equipo: su tipo, su marca y su modelo, con lo que el tipo declara. */
    public record Tecnica(
            String tipoEquipo,
            String definicionTecnica,
            String tecnologiaPredominante,
            String recomendacionesCuidado,
            String uso,
            String limpiezaCotidiana,
            String marca,
            String modelo,
            String registroInvima,
            TechnicalSheet fichaTecnica,
            List<PasoDelProtocolo> protocoloPreventivo) {
    }

    /**
     * Un protocolo del preventivo de este tipo de equipo, del 2026-10-11 (RF-14): lo que se hace en cada
     * mantenimiento, en el orden de su prioridad. Va en la sección técnica porque es del tipo y no de la
     * unidad, igual que el uso y la limpieza cotidiana. Es el de hoy: lo que se hizo en cada servicio lo
     * guarda el reporte, que copió los pasos ese día.
     */
    public record PasoDelProtocolo(int prioridad, String nombre, String descripcion, String indicacion) {
    }

    /** Quién lo fabricó y dónde. */
    public record Fabricante(String nombre, String pais) {
    }
}
