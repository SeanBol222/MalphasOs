package com.malphasos.malphasos.person.application.model.request;

import java.util.List;
import lombok.Builder;

/**
 * Datos necesarios para registrar una persona con acceso al sistema.
 *
 * <p>Reúne lo que va al modelo de dominio y lo que va al proveedor de identidad: el nombre de
 * usuario no se persiste con la persona, solo sirve para crear su usuario. La contraseña no viaja
 * desde el 2026-12-18: la genera el servicio.
 */
@Builder
public record PersonUseCaseRequest(
        String cedula,
        String primerNombre,
        String segundoNombre,
        String primerApellido,
        String segundoApellido,
        String nombreUsuario,
        List<EmailPersonUseCaseRequest> emailPersonList,
        List<PhonePersonUseCaseRequest> phonePersonList) {
}
