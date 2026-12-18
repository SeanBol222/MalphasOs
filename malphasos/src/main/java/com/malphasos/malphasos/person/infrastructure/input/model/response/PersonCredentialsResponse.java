package com.malphasos.malphasos.person.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Una persona con la cuenta que se le acaba de crear (2026-12-18): la respuesta de las tres altas y de
 * «Dar acceso». La contraseña temporal la genera el sistema y se muestra una vez; la respuesta va con
 * {@code Cache-Control: no-store}.
 *
 * <p>{@link #toString()} no la lleva, para que imprimir la respuesta no la deje en un registro.
 */
@Schema(name = "PersonCredentialsResponse")
public record PersonCredentialsResponse(
        @Schema(description = "La persona, como la devuelve cualquier otra operacion")
        PersonResponse persona,

        @Schema(description = "Nombre de usuario de la cuenta en el proveedor de identidad", example = "dpardo")
        String nombreUsuario,

        @Schema(description = "Contraseña temporal generada; se muestra una vez y hay que cambiarla al entrar",
                example = "K7mp-Q2xw-9FhT-b4Nz")
        String passwordTemporal) {

    @Override
    public String toString() {
        return "PersonCredentialsResponse[persona=" + persona + ", nombreUsuario=" + nombreUsuario
                + ", passwordTemporal=****]";
    }
}
