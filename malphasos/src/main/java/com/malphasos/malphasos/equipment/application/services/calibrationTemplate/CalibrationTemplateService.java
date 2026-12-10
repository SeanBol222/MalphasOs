package com.malphasos.malphasos.equipment.application.services.calibrationTemplate;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredEvent;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La plantilla de calibración de cada tipo. Las reglas que exigen mirar fuera del agregado viven aquí: que
 * el tipo exista y esté vigente, y que cada unidad exista y, si es nueva en el parámetro, esté vigente.
 *
 * <p>Una unidad retirada que el parámetro ya tenía puede seguir: exigir cambiarla antes de guardar
 * cualquier otro cambio haría que la pantalla no pudiera guardar nada.
 */
@Service
@RequiredArgsConstructor
public class CalibrationTemplateService implements CalibrationTemplateServicePort {

    private final CalibrationTemplatePersistencePort calibrationTemplatePersistencePort;
    private final EquipmentTypePersistencePort equipmentTypePersistencePort;
    private final MetrologyCatalogPersistencePort metrologyCatalogPersistencePort;
    private final CalibrationParameterStandardsPersistencePort calibrationParameterStandardsPersistencePort;
    private final EventDispatcherPort eventDispatcherPort;

    @Override
    @Transactional(readOnly = true)
    public CalibrationTemplate templateOf(UUID idTipoEquipo) {
        exigirTipo(idTipoEquipo);

        return calibrationTemplatePersistencePort.findByType(idTipoEquipo);
    }

    @Override
    @Transactional
    public CalibrationTemplate declare(DeclareCalibrationTemplateCommand command) {
        EquipmentType tipo = exigirTipo(command.idTipoEquipo());

        if (!tipo.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "El tipo de equipo «" + tipo.getNombre() + "» está retirado: no se le declara una plantilla de"
                            + " calibración");
        }

        CalibrationTemplate plantilla = calibrationTemplatePersistencePort.findByType(tipo.getId());
        exigirUnidades(command.parametros(), plantilla);
        plantilla.declare(command.metodo(), command.parametros());

        if (!plantilla.hasPendingEvents()) {
            return plantilla;
        }

        List<DomainEvent<? extends Payload>> eventos = plantilla.pullEvents();
        CalibrationTemplate guardada = calibrationTemplatePersistencePort.save(plantilla);
        eventDispatcherPort.dispatchAll(eventos);
        quitarPatronesDeLaUnidadCambiada(eventos);

        return guardada;
    }

    /**
     * Un parámetro que cambia de unidad pierde los patrones admitidos (decidido por el usuario): se admitieron
     * para la unidad de antes. Es otro agregado, así que se vacía por el suyo y con sus eventos, en la misma
     * transacción que la plantilla.
     */
    private void quitarPatronesDeLaUnidadCambiada(List<DomainEvent<? extends Payload>> eventos) {
        for (DomainEvent<? extends Payload> evento : eventos) {
            if (!(evento instanceof CalibrationTemplateDeclaredEvent declarada)) {
                continue;
            }

            for (UUID idParametro : declarada.payload().parametrosConUnidadCambiada()) {
                CalibrationParameterStandards patrones = calibrationParameterStandardsPersistencePort
                        .findByParameter(idParametro);
                patrones.assign(List.of());

                if (patrones.hasPendingEvents()) {
                    calibrationParameterStandardsPersistencePort.save(patrones);
                    eventDispatcherPort.dispatchAll(patrones.pullEvents());
                }
            }
        }
    }

    private EquipmentType exigirTipo(UUID idTipoEquipo) {
        return equipmentTypePersistencePort.findById(idTipoEquipo)
                .orElseThrow(() -> new EquipmentTypeNotFoundException(idTipoEquipo));
    }

    /** Cada unidad pedida existe —si no, 404 con su identificador— y, si no la tenía ya ese parámetro, está vigente. */
    private void exigirUnidades(List<ParameterDraft> pedidos, CalibrationTemplate actual) {
        if (pedidos == null) {
            return;
        }
        // Antes de consultar nada: una lista más larga que el tope la rechaza el agregado, y no vale la pena
        // hacer una consulta por parámetro para llegar a ese rechazo.
        if (pedidos.size() > CalibrationTemplate.MAXIMO_DE_PARAMETROS) {
            throw new IllegalArgumentException("Una plantilla de calibración tiene como mucho "
                    + CalibrationTemplate.MAXIMO_DE_PARAMETROS + " parámetros");
        }

        for (ParameterDraft pedido : pedidos) {
            if (pedido == null || pedido.idUnidad() == null) {
                continue;
            }

            MeasurementUnit unidad = metrologyCatalogPersistencePort.findUnitById(pedido.idUnidad())
                    .orElseThrow(() -> new MeasurementUnitNotFoundException(pedido.idUnidad()));

            boolean yaLaTenia = actual.parametroPorId(pedido.id())
                    .map(parametro -> parametro.idUnidad().equals(pedido.idUnidad()))
                    .orElse(false);

            if (!unidad.estadoActivo() && !yaLaTenia) {
                throw new IllegalArgumentException(
                        "La unidad «" + unidad.simbolo() + "» está retirada: no se elige para un parámetro");
            }
        }
    }
}
