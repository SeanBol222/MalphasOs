package com.malphasos.malphasos.equipment.application.model.calibration;

import java.util.UUID;

/**
 * Un tipo vigente, para elegir qué tipos se calibran con una calibración (V75): con qué calibración se calibra hoy
 * —nula si con ninguna— y cuántos borradores de calibración abiertos con datos tiene, que son los que impiden
 * moverlo (E6).
 */
public record EquipmentTypeForCalibration(UUID id, String nombre, CalibrationRef calibracion, int borradoresAbiertos) {

    public record CalibrationRef(UUID id, String nombre) {
    }
}
