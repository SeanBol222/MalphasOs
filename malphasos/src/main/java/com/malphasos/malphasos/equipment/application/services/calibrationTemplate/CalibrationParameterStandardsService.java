package com.malphasos.malphasos.equipment.application.services.calibrationTemplate;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los patrones de cada parámetro de calibración, como {@code VerificationStandardsService}: que el tipo
 * exista y esté vigente, que el parámetro sea vigente de su plantilla, y que cada patrón exista y —si es
 * nuevo en la lista— esté vigente. Un patrón retirado que ya estaba puede seguir: exigir quitarlo antes de
 * guardar cualquier otro cambio haría que la pantalla no pudiera guardar nada.
 */
@Service
@RequiredArgsConstructor
public class CalibrationParameterStandardsService implements CalibrationParameterStandardsServicePort {

    private final CalibrationParameterStandardsPersistencePort standardsPersistencePort;
    private final CalibrationTemplatePersistencePort calibrationTemplatePersistencePort;
    private final EquipmentTypePersistencePort equipmentTypePersistencePort;
    private final ReferenceStandardPersistencePort referenceStandardPersistencePort;
    private final EventDispatcherPort eventDispatcherPort;

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationParameterStandards> standardsOf(UUID idTipoEquipo) {
        exigirTipo(idTipoEquipo);

        return standardsOfTemplate(calibrationTemplatePersistencePort.findByType(idTipoEquipo));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationParameterStandards> standardsOfTemplate(CalibrationTemplate plantilla) {
        return standardsPersistencePort.findByParameters(
                plantilla.getParametros().stream().map(CalibrationParameter::id).toList());
    }

    @Override
    @Transactional
    public CalibrationParameterStandards assign(AssignCalibrationParameterStandardsCommand command) {
        EquipmentType tipo = exigirTipo(command.idTipoEquipo());

        if (!tipo.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "El tipo de equipo «" + tipo.getNombre() + "» está retirado: no se le asignan patrones");
        }

        CalibrationTemplate plantilla = calibrationTemplatePersistencePort.findByType(tipo.getId());
        plantilla.parametroPorId(command.idParametro())
                .orElseThrow(() -> new CalibrationParameterNotFoundException(tipo.getId(), command.idParametro()));

        CalibrationParameterStandards patrones = standardsPersistencePort.findByParameter(command.idParametro());
        exigirPatronesVigentes(command.patrones(), patrones);
        patrones.assign(command.patrones());

        if (!patrones.hasPendingEvents()) {
            return patrones;
        }

        CalibrationParameterStandards guardados = standardsPersistencePort.save(patrones);
        eventDispatcherPort.dispatchAll(patrones.pullEvents());

        return guardados;
    }

    private EquipmentType exigirTipo(UUID idTipoEquipo) {
        return equipmentTypePersistencePort.findById(idTipoEquipo)
                .orElseThrow(() -> new EquipmentTypeNotFoundException(idTipoEquipo));
    }

    private void exigirPatronesVigentes(List<UUID> pedidos, CalibrationParameterStandards actuales) {
        if (pedidos == null) {
            return;
        }
        // Antes de consultar nada: una lista más larga que el tope la rechaza el agregado.
        if (pedidos.size() > CalibrationParameterStandards.MAXIMO_DE_PATRONES) {
            throw new IllegalArgumentException("Un parámetro de calibración admite como mucho "
                    + CalibrationParameterStandards.MAXIMO_DE_PATRONES + " patrones");
        }

        for (UUID id : pedidos) {
            if (id == null) {
                continue;
            }

            ReferenceStandard patron = referenceStandardPersistencePort.findById(id)
                    .orElseThrow(() -> new ReferenceStandardNotFoundException(id));

            if (!patron.isEstadoActivo() && !actuales.admite(id)) {
                throw new IllegalArgumentException(
                        "El equipo patrón «" + patron.getNombre() + "» está retirado: no se asigna a un parámetro"
                                + " de calibración");
            }
        }
    }
}
