package com.malphasos.malphasos.person.application.model.account;

import com.malphasos.malphasos.person.domain.person.Person;

/**
 * Una persona con la cuenta que se le acaba de crear (2026-12-18): lo que devuelven las tres altas y
 * «Dar acceso». La contraseña es temporal y la genera el sistema; la ficha no la guarda.
 */
public record PersonCredentials(Person person, TemporaryCredentials credentials) {
}
