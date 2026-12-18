package com.malphasos.malphasos.person.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * Lo que hace falta para dar cuenta a una ficha que no la tiene (2026-11-02). El correo no viaja: es
 * el de la cuenta, o el primero vigente de la ficha. La contraseña tampoco, desde el 2026-12-18: la
 * genera el sistema y llega en la respuesta.
 */
@Schema(name = "AccountGrantRequest")
public record AccountGrantRequest(
        @Schema(description = "Nombre de usuario en el proveedor de identidad", example = "juan.perez")
        @NotBlank(message = "El nombre de usuario es obligatorio")
        String nombreUsuario) {
}
