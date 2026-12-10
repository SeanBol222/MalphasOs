package com.malphasos.malphasos.report.application.calibration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSnapshots;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.UUID;

/** La fotografía de una plantilla de prueba, con la unidad resuelta a «°C». */
public final class UnaFotografia {

    private UnaFotografia() {
    }

    public static CalibrationSnapshots fotografiador() {
        MetrologyCatalogServicePort metrologia = mock(MetrologyCatalogServicePort.class);
        when(metrologia.findUnitById(any())).thenAnswer(invocacion -> new MeasurementUnit(
                invocacion.getArgument(0), UUID.randomUUID(), "°C", "grado Celsius", true));

        return new CalibrationSnapshots(metrologia);
    }

    public static CalibrationSnapshot de(CalibrationTemplate plantilla) {
        return fotografiador().of(plantilla);
    }
}
