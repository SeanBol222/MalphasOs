package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Quien recibe el servicio firma el recibido de reportes cerrados (V39; solo cerrados desde el 2026-12-15).
 * Con un {@code alcance} mayor que el reporte, la misma firma va a los reportes del área o de la orden que la
 * pantalla enseñó, y solo si todo lo de ese alcance está cerrado (RF-21).
 *
 * <p>Un record compara un arreglo por referencia: {@code equals} y {@code hashCode} comparan los bytes de
 * la firma, y {@code toString} dice cuántos son en vez de volcarlos. Tampoco lleva la cédula: es un dato
 * personal y {@code toString} acaba en los registros.
 *
 * @param firma los bytes del PNG que dibujó
 * @param idPersonaRecibe si quien recibe es una persona registrada —el supervisor del cliente, V55—; entonces
 *     nombre, cédula y cargo van vacíos, porque se leen de su ficha
 * @param idsReportes los reportes que se firman, tal como los enseñó la pantalla (2026-12-15): obligatorio con
 *     {@code AREA} y {@code ORDEN}; con {@code REPORTE}, nulo o solo el de {@code id}
 */
public record SignReceiptCommand(
        UUID id, String nombre, String cedula, String cargo, byte[] firma, ReceiptScope alcance,
        UUID idPersonaRecibe, List<UUID> idsReportes) {

    public SignReceiptCommand {
        if (alcance == null) {
            alcance = ReceiptScope.REPORTE;
        }
        // Copia que admite nulos dentro: la regla que los rechaza vive en el servicio, con su mensaje.
        idsReportes = idsReportes == null ? null : Collections.unmodifiableList(new ArrayList<>(idsReportes));
    }

    /** Quien recibe por su nombre o como persona registrada, sin lista: lo de antes del 2026-12-15. */
    public SignReceiptCommand(
            UUID id, String nombre, String cedula, String cargo, byte[] firma, ReceiptScope alcance,
            UUID idPersonaRecibe) {
        this(id, nombre, cedula, cargo, firma, alcance, idPersonaRecibe, null);
    }

    /** Quien recibe, escrito en texto: lo de siempre, antes de V55. */
    public SignReceiptCommand(
            UUID id, String nombre, String cedula, String cargo, byte[] firma, ReceiptScope alcance) {
        this(id, nombre, cedula, cargo, firma, alcance, null, null);
    }

    @Override
    public boolean equals(Object otro) {
        return otro instanceof SignReceiptCommand o
                && Objects.equals(id, o.id)
                && Objects.equals(nombre, o.nombre)
                && Objects.equals(cedula, o.cedula)
                && Objects.equals(cargo, o.cargo)
                && Arrays.equals(firma, o.firma)
                && alcance == o.alcance
                && Objects.equals(idPersonaRecibe, o.idPersonaRecibe)
                && Objects.equals(idsReportes, o.idsReportes);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(id, nombre, cedula, cargo, alcance, idPersonaRecibe, idsReportes)
                + Arrays.hashCode(firma);
    }

    @Override
    public String toString() {
        return "SignReceiptCommand[id=" + id + ", nombre=" + nombre + ", cargo=" + cargo
                + ", firma=" + (firma == null ? null : firma.length + " bytes") + ", alcance=" + alcance
                + ", idPersonaRecibe=" + idPersonaRecibe
                + ", idsReportes=" + (idsReportes == null ? null : idsReportes.size() + " reportes") + "]";
    }
}
