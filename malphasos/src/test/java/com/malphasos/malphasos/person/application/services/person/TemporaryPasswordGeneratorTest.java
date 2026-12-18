package com.malphasos.malphasos.person.application.services.person;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La contraseña temporal que genera el sistema (2026-12-18): dieciséis caracteres de un alfabeto sin
 * parecidos, en cuatro grupos de cuatro separados por guion.
 */
class TemporaryPasswordGeneratorTest {

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @Test
    @DisplayName("son cuatro grupos de cuatro separados por guion: 19 caracteres, 16 sin los guiones")
    void forma() {
        String contrasena = generator.generate();

        assertThat(contrasena).hasSize(19).matches("[^-]{4}-[^-]{4}-[^-]{4}-[^-]{4}");
        assertThat(contrasena.replace("-", "")).hasSize(16);
    }

    @Test
    @DisplayName("cumple el largo que exige la política del realm, length(12), con margen")
    void largoDeLaPolitica() {
        assertThat(generator.generate().length()).isGreaterThanOrEqualTo(12);
    }

    @Test
    @DisplayName("el alfabeto tiene 57 símbolos y ninguno de los que se confunden: 0 O 1 l I")
    void alfabeto() {
        assertThat(TemporaryPasswordGenerator.ALFABETO).hasSize(57).doesNotContain("0", "O", "1", "l", "I");
        assertThat(TemporaryPasswordGenerator.ALFABETO.chars().distinct().count()).isEqualTo(57);
    }

    @Test
    @DisplayName("solo usa letras y cifras del alfabeto, y nunca un parecido, en mil contraseñas seguidas")
    void soloDelAlfabeto() {
        for (int i = 0; i < 1000; i++) {
            String sinGuiones = generator.generate().replace("-", "");

            assertThat(sinGuiones.chars())
                    .allMatch(c -> TemporaryPasswordGenerator.ALFABETO.indexOf(c) >= 0);
        }
    }

    @Test
    @DisplayName("dos seguidas difieren, y mil seguidas no repiten ninguna")
    void noSeRepiten() {
        assertThat(generator.generate()).isNotEqualTo(generator.generate());

        Set<String> vistas = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            vistas.add(generator.generate());
        }
        assertThat(vistas).hasSize(1000);
    }

    @Test
    @DisplayName("usa todo el alfabeto: en mil contraseñas aparece cada uno de sus símbolos")
    void usaTodoElAlfabeto() {
        // 16 000 sorteos sobre 57 símbolos: que falte uno tiene una probabilidad del orden de 1e-100.
        Set<Integer> usados = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            generator.generate().replace("-", "").chars().forEach(usados::add);
        }
        assertThat(usados).hasSize(57);
    }
}
