package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationPlate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El plato de una balanza visto desde arriba (lote B, 2026-12-15): cada posición en su sitio por su nombre, con la
 * regla de la captura en pantalla, y ningún dibujo si una no se sitúa o si dos caen en el mismo sitio.
 */
class CalibrationPlateTest {

    private static CalibrationSheet.Plato plato(String... nombres) {
        return CalibrationPlate.of(Arrays.asList(nombres)).orElseThrow();
    }

    private static Optional<CalibrationSheet.Plato> intento(String... nombres) {
        return CalibrationPlate.of(Arrays.asList(nombres));
    }

    @Test
    @DisplayName("las cinco posiciones con que nace la prueba: centro, y las cuatro esquinas con el frente abajo")
    void lasCincoIniciales() {
        CalibrationSheet.Plato plato = CalibrationPlate.of(UnaCalibracion.POSICIONES_INICIALES).orElseThrow();

        assertThat(plato.marcas()).extracting(CalibrationSheet.Plato.Marca::numero, CalibrationSheet.Plato.Marca::nombre,
                        CalibrationSheet.Plato.Marca::x, CalibrationSheet.Plato.Marca::y)
                .containsExactly(
                        tuple(1, "Centro", 100.0, 100.0),
                        tuple(2, "Adelante, izquierda", 36.0, 164.0),
                        tuple(3, "Atrás, izquierda", 36.0, 36.0),
                        tuple(4, "Atrás, derecha", 164.0, 36.0),
                        tuple(5, "Adelante, derecha", 164.0, 164.0));
        assertThat(plato.descripcion()).isEqualTo("Plato de la balanza visto desde arriba, con 5 posiciones numeradas:"
                + " 1, centro; 2, adelante, izquierda; 3, atrás, izquierda; 4, atrás, derecha; 5, adelante, derecha");
    }

    @Test
    @DisplayName("sin tildes ni mayúsculas: «ATRAS, IZQUIERDA» y «atrás izquierda» van al mismo sitio que «Atrás, izquierda»")
    void sinTildesNiMayusculas() {
        assertThat(plato("ATRAS, IZQUIERDA").marcas().get(0)).extracting("x", "y").containsExactly(36.0, 36.0);
        assertThat(plato("atrás izquierda").marcas().get(0)).extracting("x", "y").containsExactly(36.0, 36.0);
        assertThat(plato("CENTRO", "ADELANTE, DERECHA").marcas())
                .extracting(CalibrationSheet.Plato.Marca::x, CalibrationSheet.Plato.Marca::y)
                .containsExactly(tuple(100.0, 100.0), tuple(164.0, 164.0));
    }

    @Test
    @DisplayName("«delante», «frente» y «fondo» también sitúan, y lo que no se dice va al medio")
    void sinonimos() {
        assertThat(plato("Delante", "Frente, izquierda", "Fondo", "Derecha").marcas())
                .extracting(CalibrationSheet.Plato.Marca::x, CalibrationSheet.Plato.Marca::y)
                .containsExactly(tuple(100.0, 164.0), tuple(36.0, 164.0), tuple(100.0, 36.0), tuple(164.0, 100.0));
    }

    @Test
    @DisplayName("«centro» junto a un lado cuenta como el lado, como en la captura")
    void centroConUnLado() {
        assertThat(plato("Centro adelante").marcas().get(0)).extracting("x", "y").containsExactly(100.0, 164.0);
    }

    @Test
    @DisplayName("una posición que no se deja situar deja el plato sin dibujo")
    void unaQueNoSeSitua() {
        assertThat(intento("Centro", "Esquina")).isEmpty();
        assertThat(intento("Borde")).isEmpty();
    }

    @Test
    @DisplayName("dos que caen en el mismo sitio no se dibujan: «Adelante izq.» y «Adelante der.» van los dos al frente")
    void dosEnElMismoSitio() {
        assertThat(intento("Centro", "Adelante izq.", "Atrás izq.", "Atrás der.", "Adelante der.")).isEmpty();
        assertThat(intento("Adelante izq.", "Adelante der.")).isEmpty();
        assertThat(intento("Centro", "centro")).isEmpty();
    }

    @Test
    @DisplayName("un nombre nulo deja el plato sin dibujo")
    void nombreNulo() {
        List<String> conNulo = new ArrayList<>(List.of("Centro"));
        conNulo.add(null);

        assertThat(CalibrationPlate.of(conNulo)).isEmpty();
    }

    @Test
    @DisplayName("sin posiciones no hay plato")
    void sinPosiciones() {
        assertThat(CalibrationPlate.of(List.of())).isEmpty();
        assertThat(CalibrationPlate.of(null)).isEmpty();
    }

    @Test
    @DisplayName("dos posiciones bastan, numeradas 1 y 2")
    void dosPosiciones() {
        CalibrationSheet.Plato plato = plato("Centro", "Adelante");

        assertThat(plato.marcas()).extracting(CalibrationSheet.Plato.Marca::numero, CalibrationSheet.Plato.Marca::x,
                        CalibrationSheet.Plato.Marca::y)
                .containsExactly(tuple(1, 100.0, 100.0), tuple(2, 100.0, 164.0));
        assertThat(plato.descripcion()).isEqualTo(
                "Plato de la balanza visto desde arriba, con 2 posiciones numeradas: 1, centro; 2, adelante");
    }

    @Test
    @DisplayName("una sola posición se dice en singular")
    void unaSola() {
        assertThat(plato("Centro").descripcion())
                .isEqualTo("Plato de la balanza visto desde arriba, con 1 posición numerada: 1, centro");
    }

    @Test
    @DisplayName("nueve posiciones, una por sitio del plato, se dibujan todas")
    void nueve() {
        CalibrationSheet.Plato plato = plato("Centro", "Adelante", "Atrás", "Izquierda", "Derecha",
                "Adelante, izquierda", "Adelante, derecha", "Atrás, izquierda", "Atrás, derecha");

        assertThat(plato.marcas()).hasSize(9);
        assertThat(plato.marcas()).extracting(CalibrationSheet.Plato.Marca::numero)
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9);
    }
}
