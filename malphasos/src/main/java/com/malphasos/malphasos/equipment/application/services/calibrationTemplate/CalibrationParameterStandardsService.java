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
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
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
 * Los patrones de cada parámetro de calibración, como {@code VerificationStandardsService}: que la calibración
 * exista y esté vigente (V75: antes era el tipo), que el parámetro sea vigente de ella, y que cada patrón exista y
 * —si es nuevo en la lista— esté vigente. Un patrón retirado que ya estaba puede seguir: exigir quitarlo antes de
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

        return calibrationTemplatePersistencePort.findByType(idTipoEquipo).map(this::standardsOfTemplate)
                .orElseGet(List::of);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationParameterStandards> standardsOfCalibration(UUID idPlantilla) {
        return standardsOfTemplate(exigirPlantilla(idPlantilla));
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
        CalibrationTemplate plantilla = exigirPlantilla(command.idPlantilla());

        if (!plantilla.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "La calibración «" + plantilla.getNombre() + "» está retirada: no se le asignan patrones");
        }

        plantilla.parametroPorId(command.idParametro()).orElseThrow(
                () -> new CalibrationParameterNotFoundException(plantilla.getId(), command.idParametro()));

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

    private void exigirTipo(UUID idTipoEquipo) {
        if (equipmentTypePersistencePort.findById(idTipoEquipo).isEmpty()) {
            throw new EquipmentTypeNotFoundException(idTipoEquipo);
        }
    }

    private CalibrationTemplate exigirPlantilla(UUID idPlantilla) {
        return calibrationTemplatePersistencePort.findById(idPlantilla)
                .orElseThrow(() -> new CalibrationTemplateNotFoundException(idPlantilla));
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
