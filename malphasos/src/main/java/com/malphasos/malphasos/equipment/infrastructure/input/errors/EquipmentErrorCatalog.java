package com.malphasos.malphasos.equipment.infrastructure.input.errors;

import lombok.Getter;

/**
 * Códigos de error propios de este contexto. Cuarta copia de la estructura.
 *
 * <p>Un código de "no existe" nunca se comparte con uno de "datos inválidos": salen con estados
 * HTTP distintos, y un cliente que solo mire el código no podría distinguirlos.
 */
@Getter
public enum EquipmentErrorCatalog {
    MANUFACTURER_NOT_FOUND("ERR_EQUIPMENT_001", "Manufacturer not found"),
    BRAND_NOT_FOUND("ERR_EQUIPMENT_002", "Brand not found"),
    EQUIPMENT_TYPE_NOT_FOUND("ERR_EQUIPMENT_003", "Equipment type not found"),
    EQUIPMENT_NOT_FOUND("ERR_EQUIPMENT_004", "Brand-type association not found"),
    MODEL_NOT_FOUND("ERR_EQUIPMENT_005", "Model not found"),
    CLIENT_EQUIPMENT_NOT_FOUND("ERR_EQUIPMENT_006", "Client equipment not found"),
    INVALID_EQUIPMENT_DATA("ERR_EQUIPMENT_007", "Invalid equipment data"),

    // Referencias hacia otros modulos. Llevan codigo propio aunque la excepcion venga de fuera:
    // el cliente del API necesita saber cual de las referencias fallo, y "datos invalidos" no se
    // lo dice.
    COUNTRY_NOT_FOUND("ERR_EQUIPMENT_008", "Country not found"),
    SERVICE_AREA_NOT_FOUND("ERR_EQUIPMENT_009", "Service area not found"),

    // Reglas de negocio que rechazan una operacion valida en sus datos. No entran por
    // INVALID_EQUIPMENT_DATA: el area de destino existe, esta abierta y el identificador es
    // correcto; lo que falla es que la unidad es de otro cliente.
    CROSS_CLIENT_RELOCATION("ERR_EQUIPMENT_010", "Relocation across clients is not allowed"),

    // El catalogo metrologico, del 2026-10-03. Las dos primeras son "no existe" y van con 404; la
    // tercera NO es "datos invalidos" y tampoco "no existe": las dos filas existen y los dos
    // identificadores son correctos, lo que falla es la combinacion. Es el mismo caso que
    // CROSS_CLIENT_RELOCATION, y por eso lleva codigo propio.
    MAGNITUDE_NOT_FOUND("ERR_EQUIPMENT_011", "Magnitude not found"),
    MEASUREMENT_UNIT_NOT_FOUND("ERR_EQUIPMENT_012", "Measurement unit not found"),
    UNIT_OUTSIDE_MAGNITUDE("ERR_EQUIPMENT_013", "The unit does not belong to that magnitude"),

    // Los protocolos de mantenimiento, del 2026-10-10. El primero es "no existe"; los otros dos son
    // conflictos con el estado actual —otro protocolo ya tiene ese nombre, o este lo usan tipos
    // vigentes—, no datos mal formados, y por eso no entran por INVALID_EQUIPMENT_DATA.
    PROTOCOL_NOT_FOUND("ERR_EQUIPMENT_014", "Protocol not found"),
    PROTOCOL_NAME_TAKEN("ERR_EQUIPMENT_015", "A protocol with that name already exists"),
    PROTOCOL_IN_USE("ERR_EQUIPMENT_016", "The protocol is assigned to active equipment types"),
    // El catálogo de equipos patrón, del 2026-10-14.
    REFERENCE_STANDARD_NOT_FOUND("ERR_EQUIPMENT_017", "Reference standard not found"),
    REFERENCE_STANDARD_SERIAL_TAKEN("ERR_EQUIPMENT_018", "A reference standard with that serial already exists"),
    REFERENCE_STANDARD_INTERNAL_CODE_TAKEN("ERR_EQUIPMENT_019",
            "A reference standard with that internal code already exists"),
    // La hoja de vida en PDF, del 2026-10-18.
    LIFE_SHEET_PDF_UNAVAILABLE("ERR_EQUIPMENT_020", "The life sheet PDF could not be generated"),

    // V50: como CROSS_CLIENT_RELOCATION, el area de destino es valida y lo que choca es el estado de la
    // unidad, que esta en una orden sin ejecutar.
    RELOCATION_DURING_WORK_ORDER("ERR_EQUIPMENT_021", "The unit is in a work order that has not been executed"),

    // V60: los patrones de cada verificacion. Una verificacion que no es de ese tipo es "no existe", con
    // codigo propio para no confundirla con el tipo que si existe.
    VERIFICATION_NOT_FOUND("ERR_EQUIPMENT_022", "The equipment type has no such verification"),

    // V61: lo que se le hizo a un equipo fuera de MalphasOS. Una que no es de ese equipo es "no existe".
    EXTERNAL_INTERVENTION_NOT_FOUND("ERR_EQUIPMENT_023", "External intervention not found"),

    // 2026-12-05: corregir el modelo y la serie de una unidad. Como RELOCATION_DURING_WORK_ORDER, los datos son
    // validos y lo que choca es el estado de la unidad, o la serie que ya tiene otra.
    CLIENT_EQUIPMENT_IN_USE("ERR_EQUIPMENT_024", "The unit already has reports, a photo or external interventions"),
    CLIENT_EQUIPMENT_SERIAL_TAKEN("ERR_EQUIPMENT_025", "Another unit of that model already has that serial"),

    // V70: la plantilla de calibracion de un tipo. Un parametro que no es de esa plantilla es "no existe", con
    // codigo propio para no confundirlo con el tipo que si existe.
    CALIBRATION_PARAMETER_NOT_FOUND("ERR_EQUIPMENT_026", "The calibration template has no such parameter"),

    // V75: las calibraciones compartidas. La primera es "no existe"; las otras dos son conflictos con el estado
    // actual —otra vigente ya tiene ese nombre, o un tipo tiene borradores de calibracion abiertos con datos—, no
    // datos mal formados.
    CALIBRATION_TEMPLATE_NOT_FOUND("ERR_EQUIPMENT_027", "Calibration template not found"),
    CALIBRATION_TEMPLATE_NAME_TAKEN("ERR_EQUIPMENT_028", "An active calibration template with that name already exists"),
    CALIBRATION_TEMPLATE_TYPE_IN_OPEN_REPORTS("ERR_EQUIPMENT_029",
            "The equipment type has open calibration drafts with data"),

    // V77: el certificado en PDF de un patron y su lectura con IA. El patron retirado, la lectura ya confirmada y la
    // serie sin confirmar son conflictos con el estado; leer sin clave es un conflicto con como esta instalado el
    // servidor. El PDF que no sirve es un dato invalido, pero con codigo propio para que la pantalla sepa que fue el
    // archivo; y el que pesa de mas va con 413, como el tope de la subida.
    REFERENCE_STANDARD_RETIRED("ERR_EQUIPMENT_030", "The reference standard is retired"),
    CERTIFICATE_PDF_INVALID("ERR_EQUIPMENT_031", "The file is not a readable PDF"),
    CERTIFICATE_PDF_TOO_MANY_PAGES("ERR_EQUIPMENT_032", "The PDF has more than 30 pages"),
    CERTIFICATE_PDF_TOO_LARGE("ERR_EQUIPMENT_033", "The PDF is larger than 20 MB"),
    CERTIFICATE_READER_UNAVAILABLE("ERR_EQUIPMENT_034", "This server does not read certificates"),
    CERTIFICATE_READING_LIMIT("ERR_EQUIPMENT_035", "Too many certificate readings in the last hour"),
    CERTIFICATE_READING_NOT_FOUND("ERR_EQUIPMENT_036", "Certificate reading not found"),
    CERTIFICATE_READING_ALREADY_CONFIRMED("ERR_EQUIPMENT_037", "The certificate reading is already confirmed"),
    CERTIFICATE_SERIAL_MISMATCH("ERR_EQUIPMENT_038", "The serial read in the certificate does not match"),
    CERTIFICATE_FILE_NOT_FOUND("ERR_EQUIPMENT_039", "The reference standard has no such certificate PDF"),
    CERTIFICATE_INSPECTION_UNAVAILABLE("ERR_EQUIPMENT_040", "The certificate could not be checked right now");

    private final String code;
    private final String message;

    EquipmentErrorCatalog(String code, String message) {
        this.code = code;
        this.message = message;
    }
}
