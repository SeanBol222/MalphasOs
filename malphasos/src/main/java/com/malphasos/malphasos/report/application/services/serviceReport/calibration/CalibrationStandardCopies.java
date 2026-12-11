package com.malphasos.malphasos.report.application.services.serviceReport.calibration;

import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Cómo se copia un equipo patrón del catálogo a un parámetro de calibración (D1, 2026-12-10): su ficha, y la
 * incertidumbre con el factor k que su certificado vigente declara <b>para la unidad del parámetro</b>.
 *
 * <p>Lo usan las dos puertas que ponen un patrón en un parámetro —el ingeniero, al elegirlo, y la orden, al
 * repartir sus patrones—, para que las dos dejen la misma copia.
 */
public final class CalibrationStandardCopies {

    private CalibrationStandardCopies() {
    }

    /** La incertidumbre que el certificado del patrón declara para esa unidad, si la declara. */
    public static Optional<StandardUncertainty> uncertaintyFor(ReferenceStandard patron, UUID idUnidad) {
        return patron.getIncertidumbres().stream().filter(u -> u.idUnidad().equals(idUnidad)).findFirst();
    }

    /**
     * La copia del patrón, con su incertidumbre y k de esa unidad, tomada hoy.
     *
     * @param incertidumbre la declarada para la unidad del parámetro; ver {@link #uncertaintyFor}
     */
    public static CalibrationStandardCopy copyOf(
            ReferenceStandard patron, StandardUncertainty incertidumbre, LocalDate hoy, boolean desdeOrden) {
        ReferenceStandardSheet ficha = patron.getFicha();

        return new CalibrationStandardCopy(patron.getId(), incertidumbre.idUnidad(), desdeOrden, hoy, patron.getNombre(), patron.getMarca(),
                patron.getSerie(), patron.getCertificado(), patron.getVencimientoCertificado(), ficha.modelo(),
                ficha.codigoInterno(), ficha.rango(), ficha.resolucion(), ficha.fechaCalibracion(),
                ficha.empresaCalibradora(), incertidumbre.incertidumbre(), incertidumbre.factorCobertura());
    }
}
