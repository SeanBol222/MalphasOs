package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * La sección de calibración de un reporte (2026-12-10, lote 2): las condiciones ambientales y, por parámetro
 * de la plantilla, la resolución, los patrones y las lecturas.
 *
 * <p>Que un reporte la tenga es lo que lo hace <b>un reporte de calibración</b>: con ella no hay lecturas ni
 * patrones de verificación, y sin ella ninguna operación de calibración se admite. Es inmutable y cada
 * cambio devuelve otra: el agregado decide si algo cambió comparando las dos.
 *
 * <p><b>No guarda nada calculado.</b> El error, la desviación, la incertidumbre y la conformidad se
 * recalculan con {@link GumCalculator} cada vez que se piden.
 */
public record CalibrationRecord(AmbientConditions condiciones, List<ParameterRecord> parametros) {

    public CalibrationRecord {
        condiciones = condiciones == null ? AmbientConditions.empty() : condiciones;
        parametros = parametros == null ? List.of() : List.copyOf(parametros);
    }

    /** La de un reporte que acaba de entrar en modo calibración. */
    public static CalibrationRecord empty() {
        return new CalibrationRecord(AmbientConditions.empty(), List.of());
    }

    public Optional<ParameterRecord> parametro(UUID idParametro) {
        return parametros.stream().filter(p -> p.idParametro().equals(idParametro)).findFirst();
    }

    /** Sustituye los datos del parámetro, o los pone si no estaban, y descarta los parámetros que quedan vacíos. */
    public CalibrationRecord con(ParameterRecord parametro) {
        List<ParameterRecord> nuevos = new ArrayList<>();
        boolean puesto = false;
        for (ParameterRecord actual : parametros) {
            if (actual.idParametro().equals(parametro.idParametro())) {
                puesto = true;
                if (!parametro.vacio()) {
                    nuevos.add(parametro);
                }
            } else {
                nuevos.add(actual);
            }
        }
        if (!puesto && !parametro.vacio()) {
            nuevos.add(parametro);
        }

        return new CalibrationRecord(condiciones, nuevos);
    }

    public CalibrationRecord con(AmbientConditions nuevas) {
        return new CalibrationRecord(nuevas, parametros);
    }

    /** Si dice lo mismo que otra. */
    public boolean diceLoMismoQue(CalibrationRecord otra) {
        return condiciones.equals(otra.condiciones)
                && parametros.size() == otra.parametros.size()
                && parametros.stream().allMatch(p -> otra.parametro(p.idParametro())
                        .map(p::diceLoMismoQue)
                        .orElse(false));
    }
}
