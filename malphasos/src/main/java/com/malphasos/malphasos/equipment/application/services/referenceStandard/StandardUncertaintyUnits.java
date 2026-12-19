package com.malphasos.malphasos.equipment.application.services.referenceStandard;

import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import java.util.List;

/**
 * Las unidades de las incertidumbres que se declaran en un patrón (V70): cada una existe —si no, 404 con su
 * identificador— y, si el patrón no la declaraba ya, está vigente. Una sola regla para declarar con el formulario y
 * para confirmar un certificado leído (V77).
 */
final class StandardUncertaintyUnits {

    private StandardUncertaintyUnits() {
    }

    static void require(
            MetrologyCatalogPersistencePort metrologyCatalogPersistencePort, List<StandardUncertainty> pedidas,
            ReferenceStandard patron) {
        if (pedidas == null) {
            return;
        }
        // Antes de consultar nada: una lista más larga que el tope la rechaza el agregado.
        if (pedidas.size() > ReferenceStandard.MAXIMO_DE_INCERTIDUMBRES) {
            throw new IllegalArgumentException("Un certificado declara como mucho "
                    + ReferenceStandard.MAXIMO_DE_INCERTIDUMBRES + " incertidumbres");
        }

        for (StandardUncertainty pedida : pedidas) {
            if (pedida == null || pedida.idUnidad() == null) {
                continue;
            }

            MeasurementUnit unidad = metrologyCatalogPersistencePort.findUnitById(pedida.idUnidad())
                    .orElseThrow(() -> new MeasurementUnitNotFoundException(pedida.idUnidad()));

            boolean yaLaDeclaraba = patron.getIncertidumbres().stream()
                    .anyMatch(actual -> actual.idUnidad().equals(pedida.idUnidad()));

            if (!unidad.estadoActivo() && !yaLaDeclaraba) {
                throw new IllegalArgumentException(
                        "La unidad «" + unidad.simbolo() + "» está retirada: no se declara una incertidumbre en ella");
            }
        }
    }
}
