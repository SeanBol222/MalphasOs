package com.malphasos.malphasos.workorder.application.services.workOrderStandards;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Lo que el catálogo dice de los patrones de un tipo, visto desde la orden (V60).
 *
 * <p>Una orden lleva para un tipo los patrones que el catálogo admite en <b>alguna</b> de sus verificaciones
 * vigentes: una foránea no puede decirlo, porque el tipo está un salto por encima de la verificación. Y si
 * entre todos hay uno solo vigente —activo y con el certificado al día—, la orden lo pone sola.
 *
 * <p><b>En una orden de calibración, además, los de los parámetros de la plantilla de calibración del tipo</b> (lote 2,
 * 2026-12-10, D11). En una orden de otro servicio no: un patrón admitido solo para calibrar no se ofrece ni se
 * acepta en un preventivo, porque ahí no hay parámetro al que repartirlo.
 *
 * <p>Vive aparte del servicio de patrones de la orden porque lo usan los dos servicios del módulo: el de
 * patrones al asignarlos y el de órdenes al añadir el primer equipo de un tipo.
 */
@Component
public class WorkOrderStandardsCatalog {

    private final VerificationStandardsServicePort verificationStandardsServicePort;
    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    private final ReferenceStandardServicePort referenceStandardServicePort;
    private final Clock reloj;

    /**
     * El día es el de la zona de la empresa y no el del servidor, como en el documento de la orden: en
     * Bogotá, desde las siete de la noche, el de Greenwich ya es mañana.
     */
    @Autowired
    public WorkOrderStandardsCatalog(
            VerificationStandardsServicePort verificationStandardsServicePort,
            CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            @Value("${app.time-zone:America/Bogota}") String zona) {
        this(verificationStandardsServicePort, calibrationParameterStandardsServicePort, referenceStandardServicePort,
                Clock.system(ZoneId.of(zona)));
    }

    WorkOrderStandardsCatalog(
            VerificationStandardsServicePort verificationStandardsServicePort,
            CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            Clock reloj) {
        this.verificationStandardsServicePort = verificationStandardsServicePort;
        this.calibrationParameterStandardsServicePort = calibrationParameterStandardsServicePort;
        this.referenceStandardServicePort = referenceStandardServicePort;
        this.reloj = reloj;
    }

    /**
     * Los patrones que el catálogo admite en alguna verificación vigente del tipo y, si la orden es de calibración,
     * en algún parámetro vigente de su plantilla de calibración.
     */
    public Set<UUID> admitted(UUID idTipoEquipo, ServiceType tipoServicio) {
        Set<UUID> admitidos = new LinkedHashSet<>();
        verificationStandardsServicePort.standardsOf(idTipoEquipo).stream()
                .map(VerificationStandards::getPatrones)
                .forEach(admitidos::addAll);
        if (tipoServicio == ServiceType.CALIBRACION) {
            calibrationParameterStandardsServicePort.standardsOf(idTipoEquipo).stream()
                    .map(CalibrationParameterStandards::getPatrones)
                    .forEach(admitidos::addAll);
        }

        return admitidos;
    }

    /**
     * El único patrón vigente hoy entre los que el catálogo admite para el tipo, si hay exactamente uno.
     * Con varios no se elige: decide quien arma la orden.
     */
    public Optional<UUID> onlyCurrent(UUID idTipoEquipo, ServiceType tipoServicio) {
        LocalDate hoy = LocalDate.now(reloj);
        List<UUID> vigentes = admitted(idTipoEquipo, tipoServicio).stream()
                .map(referenceStandardServicePort::findById)
                .filter(patron -> patron.isEstadoActivo() && patron.vigenteEl(hoy))
                .map(ReferenceStandard::getId)
                .toList();

        return vigentes.size() == 1 ? Optional.of(vigentes.getFirst()) : Optional.empty();
    }
}
