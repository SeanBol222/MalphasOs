package com.malphasos.malphasos.person.application.services.person;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Genera la contraseña temporal de una cuenta (2026-12-18): al restablecerla, al dar acceso y en las
 * tres altas. Hasta entonces la escribía quien administraba, y la pantalla tenía que conocer la
 * política del realm para no recibir un 400; ahora la pone el sistema y la muestra una vez.
 *
 * <p>Dieciséis caracteres en cuatro grupos de cuatro separados por guion —{@code K7mp-Q2xw-9FhT-b4Nz}—,
 * de un alfabeto de 57 símbolos sin los que se confunden al dictarla o copiarla a mano ({@code 0 O 1 l
 * I}): unos 93 bits. Cumple la política del realm ({@code length(12) and notUsername and notEmail}):
 * el largo sobra y un usuario o un correo no tienen guiones en esas posiciones.
 *
 * <p>No guarda nada entre llamadas; {@link SecureRandom} es seguro entre hilos.
 */
@Component
public class TemporaryPasswordGenerator {

    /** Sin {@code 0 O 1 l I}: 8 cifras, 24 mayúsculas y 25 minúsculas. */
    static final String ALFABETO = "23456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

    static final int GRUPOS = 4;
    static final int POR_GRUPO = 4;

    private static final SecureRandom AZAR = new SecureRandom();

    public String generate() {
        StringBuilder contrasena = new StringBuilder(GRUPOS * POR_GRUPO + GRUPOS - 1);

        for (int grupo = 0; grupo < GRUPOS; grupo++) {
            if (grupo > 0) {
                contrasena.append('-');
            }
            for (int i = 0; i < POR_GRUPO; i++) {
                contrasena.append(ALFABETO.charAt(AZAR.nextInt(ALFABETO.length())));
            }
        }

        return contrasena.toString();
    }
}
