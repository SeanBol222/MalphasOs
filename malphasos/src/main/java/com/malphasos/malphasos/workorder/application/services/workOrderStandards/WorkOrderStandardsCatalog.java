package com.malphasos.malphasos.workorder.application.services.workOrderStandards;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.ParameterOffer;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
 * <p><b>Un tipo que se calibra en la orden</b> —orden de calibración y plantilla declarada, la regla con la que el
 * reporte decide que es de calibración— <b>se mira por sus parámetros</b> (2026-12-11): la orden dice cuáles tiene y
 * qué patrones admite cada uno, y el único que pone sola se busca solo entre los que de verdad llegan a un parámetro.
 * Sus reportes no llevan patrones de verificación, así que uno admitido solo para verificar no cuenta ahí.
 *
 * <p>Vive aparte del servicio de patrones de la orden porque lo usan los dos servicios del módulo: el de
 * patrones al asignarlos y el de órdenes al añadir el primer equipo de un tipo.
 */
@Component
public class WorkOrderStandardsCatalog {

    private final VerificationStandardsServicePort verificationStandardsServicePort;
    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    private final CalibrationTemplateServicePort calibrationTemplateServicePort;
    private final MetrologyCatalogServicePort metrologyCatalogServicePort;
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
            CalibrationTemplateServicePort calibrationTemplateServicePort,
            MetrologyCatalogServicePort metrologyCatalogServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            @Value("${app.time-zone:America/Bogota}") String zona) {
        this(verificationStandardsServicePort, calibrationParameterStandardsServicePort, calibrationTemplateServicePort,
                metrologyCatalogServicePort, referenceStandardServicePort, Clock.system(ZoneId.of(zona)));
    }

    WorkOrderStandardsCatalog(
            VerificationStandardsServicePort verificationStandardsServicePort,
            CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort,
            CalibrationTemplateServicePort calibrationTemplateServicePort,
            MetrologyCatalogServicePort metrologyCatalogServicePort,
            ReferenceStandardServicePort referenceStandardServicePort,
            Clock reloj) {
        this.verificationStandardsServicePort = verificationStandardsServicePort;
        this.calibrationParameterStandardsServicePort = calibrationParameterStandardsServicePort;
        this.calibrationTemplateServicePort = calibrationTemplateServicePort;
        this.metrologyCatalogServicePort = metrologyCatalogServicePort;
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
     * Los parámetros de la plantilla del tipo, en su orden, con su unidad y los patrones que el catálogo admite para
     * cada uno, si el tipo se calibra en esta orden; vacía si no. Es lo que la pantalla de la orden pinta por
     * parámetro: los patrones se siguen eligiendo por tipo.
     */
    public List<ParameterOffer> parameters(UUID idTipoEquipo, ServiceType tipoServicio) {
        Optional<CalibrationTemplate> plantilla = plantillaQueCalibra(idTipoEquipo, tipoServicio);
        if (plantilla.isEmpty()) {
            return List.of();
        }

        Map<UUID, Set<UUID>> porParametro = calibrationParameterStandardsServicePort.standardsOf(idTipoEquipo).stream()
                .collect(Collectors.toMap(CalibrationParameterStandards::getIdParametro,
                        CalibrationParameterStandards::getPatrones));
        Map<UUID, String> simbolos = new HashMap<>();

        return plantilla.get().getParametros().stream()
                .map(parametro -> new ParameterOffer(parametro.id(), parametro.nombre(), parametro.idUnidad(),
                        simbolos.computeIfAbsent(parametro.idUnidad(),
                                idUnidad -> metrologyCatalogServicePort.findUnitById(idUnidad).simbolo()),
                        porParametro.getOrDefault(parametro.id(), Set.of())))
                .toList();
    }

    /**
     * El único patrón vigente hoy entre los que el catálogo admite para el tipo, si hay exactamente uno.
     * Con varios no se elige: decide quien arma la orden.
     *
     * <p>En un tipo que se calibra en esta orden solo cuentan los que <b>llegan</b> a algún parámetro de la plantilla:
     * admitidos por él, activos, con el certificado vigente hoy y con su incertidumbre en la unidad de ese parámetro,
     * la misma regla con la que la orden los reparte a los reportes. Contar otro —uno de verificación, uno sin U—
     * impedía poner solo el que de verdad llega, o ponía uno que no llega a ninguna parte.
     */
    public Optional<UUID> onlyCurrent(UUID idTipoEquipo, ServiceType tipoServicio) {
        LocalDate hoy = LocalDate.now(reloj);
        Optional<CalibrationTemplate> plantilla = plantillaQueCalibra(idTipoEquipo, tipoServicio);
        List<UUID> vigentes = plantilla.isPresent()
                ? lleganALaCalibracion(plantilla.get(), hoy)
                : admitted(idTipoEquipo, tipoServicio).stream()
                        .map(referenceStandardServicePort::findById)
                        .filter(patron -> patron.isEstadoActivo() && patron.vigenteEl(hoy))
                        .map(ReferenceStandard::getId)
                        .toList();

        return vigentes.size() == 1 ? Optional.of(vigentes.getFirst()) : Optional.empty();
    }

    /** Los patrones que la orden llevaría a algún parámetro de la plantilla hoy, sin repetidos. */
    private List<UUID> lleganALaCalibracion(CalibrationTemplate plantilla, LocalDate hoy) {
        Map<UUID, ReferenceStandard> leidos = new HashMap<>();
        Set<UUID> llegan = new LinkedHashSet<>();

        for (CalibrationParameterStandards delParametro :
                calibrationParameterStandardsServicePort.standardsOf(plantilla.getIdTipoEquipo())) {
            Optional<CalibrationParameter> parametro = plantilla.parametroPorId(delParametro.getIdParametro());
            if (parametro.isEmpty()) {
                continue;
            }
            delParametro.getPatrones().stream()
                    .map(idPatron -> leidos.computeIfAbsent(idPatron, referenceStandardServicePort::findById))
                    .filter(patron -> patron.incertidumbreParaCalibrarEl(hoy, parametro.get().idUnidad()).isPresent())
                    .map(ReferenceStandard::getId)
                    .forEach(llegan::add);
        }

        return List.copyOf(llegan);
    }

    /**
     * La plantilla con la que se calibra el tipo en esta orden: la de una orden de calibración, si está declarada
     * —tiene parámetros—. Es la regla de {@code CalibrationEligibility} para un borrador nuevo, que es lo que abre el
     * primer equipo de un tipo; aquí no se puede usar aquella, que es de {@code report}.
     */
    private Optional<CalibrationTemplate> plantillaQueCalibra(UUID idTipoEquipo, ServiceType tipoServicio) {
        if (tipoServicio != ServiceType.CALIBRACION) {
            return Optional.empty();
        }

        return Optional.of(calibrationTemplateServicePort.templateOf(idTipoEquipo)).filter(CalibrationTemplate::declarada);
    }
}
