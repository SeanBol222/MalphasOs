package com.malphasos.malphasos.person.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * La contraseña temporal que el sistema acaba de poner en una cuenta al restablecerla (2026-12-18),
 * con el usuario con el que se entra. Se muestra una vez: la respuesta va con
 * {@code Cache-Control: no-store} y Keycloak obliga a cambiarla al entrar.
 *
 * <p>{@link #toString()} no la lleva, para que imprimir la respuesta no la deje en un registro.
 */
@Schema(name = "TemporaryPasswordResponse")
public record TemporaryPasswordResponse(
        @Schema(description = "Nombre de usuario de la cuenta en el proveedor de identidad", example = "dpardo")
        String nombreUsuario,

        @Schema(description = "Contraseña temporal generada; se muestra una vez y hay que cambiarla al entrar",
                example = "K7mp-Q2xw-9FhT-b4Nz")
        String passwordTemporal) {

    @Override
    public String toString() {
        return "TemporaryPasswordResponse[nombreUsuario=" + nombreUsuario + ", passwordTemporal=****]";
    }
}
