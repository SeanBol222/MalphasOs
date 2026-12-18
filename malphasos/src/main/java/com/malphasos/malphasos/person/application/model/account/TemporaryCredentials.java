package com.malphasos.malphasos.person.application.model.account;

/**
 * El usuario de una cuenta y la contraseña temporal que el sistema acaba de ponerle (2026-12-18).
 * Keycloak obliga a cambiarla al entrar.
 *
 * <p>{@link #toString()} no la lleva: la contraseña se entrega una vez a quien la pidió y no debe
 * acabar en ningún registro por imprimir el objeto.
 */
public record TemporaryCredentials(String userName, String temporaryPassword) {

    @Override
    public String toString() {
        return "TemporaryCredentials[userName=" + userName + ", temporaryPassword=****]";
    }
}
