package com.malphasos.malphasos.report.application.services.serviceReport.calibration;

import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Toma la fotografía de una plantilla de calibración: lo que el reporte lee de ella en vivo y lo que el cierre
 * congela (lote 2, 2026-12-10). Es la única pieza del módulo de reportes que conoce la forma de la plantilla del
 * catálogo; el resto trabaja con {@link CalibrationSnapshot}.
 */
@Component
@RequiredArgsConstructor
public class CalibrationSnapshots {

    private final MetrologyCatalogServicePort metrologyCatalogServicePort;

    /**
     * La plantilla de hoy, con el símbolo de la unidad de cada parámetro y el nombre de su familia, que decide el
     * diseño del informe (lote B, 2026-12-15); sin familia si la plantilla no está declarada.
     */
    public CalibrationSnapshot of(CalibrationTemplate plantilla) {
        // Una consulta por unidad distinta, no por parámetro: varios parámetros comparten unidad.
        Map<UUID, String> simbolos = new HashMap<>();

        List<CalibrationSnapshot.Parameter> parametros = plantilla.getParametros().stream()
                .map(parametro -> new CalibrationSnapshot.Parameter(parametro.id(), parametro.nombre(),
                        parametro.idUnidad(),
                        simbolos.computeIfAbsent(parametro.idUnidad(),
                                id -> metrologyCatalogServicePort.findUnitById(id).simbolo()),
                        parametro.resolucionEnCero(),
                        parametro.pruebas().stream().map(CalibrationSnapshots::prueba).toList()))
                .toList();

        return new CalibrationSnapshot(plantilla.getMetodo(), parametros, CalibrationSnapshot.ACEPTACION_SIMPLE,
                CalibrationSnapshot.GUM_1,
                plantilla.declarada() && plantilla.getFamilia() != null ? plantilla.getFamilia().name() : null);
    }

    /** Una prueba de la plantilla, sin el símbolo de la unidad, que es del parámetro. */
    static CalibrationSnapshot.Test prueba(CalibrationTest prueba) {
        return new CalibrationSnapshot.Test(prueba.id(), prueba.forma().name(), prueba.repeticiones(), prueba.carga(),
                prueba.puntos().stream().map(CalibrationSnapshots::punto).toList());
    }

    private static CalibrationSnapshot.Point punto(CalibrationPoint punto) {
        return new CalibrationSnapshot.Point(punto.id(), punto.orden(), punto.valor(), punto.posicion(), punto.emp(),
                punto.empInterpolado());
    }
}
