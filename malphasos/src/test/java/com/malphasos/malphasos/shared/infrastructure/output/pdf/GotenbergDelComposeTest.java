package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Lo que {@link GotenbergDelCompose} dice cuando el compose no trae lo que busca (2026-12-11): un compose
 * mal escrito tumba todas las pruebas de los PDF a la vez, y un {@code NullPointerException} sin mensaje no
 * dice cuál de las cuatro cosas falta.
 */
class GotenbergDelComposeTest {

    @TempDir
    private Path directorio;

    private Path compose(String texto) throws IOException {
        return Files.writeString(directorio.resolve("docker-compose.prueba.yaml"), texto);
    }

    @Test
    @DisplayName("de un compose bien escrito saca la imagen y la orden, en su orden")
    void leeLaImagenYLaOrden() throws IOException {
        Path archivo = compose("""
                services:
                  gotenberg:
                    image: gotenberg/gotenberg:8.38.1
                    command:
                      - gotenberg
                      - "--chromium-allow-list=^file:///tmp/"
                """);

        assertThat(GotenbergDelCompose.servicio(archivo)).isEqualTo(new GotenbergDelCompose.Servicio(
                "gotenberg/gotenberg:8.38.1", List.of("gotenberg", "--chromium-allow-list=^file:///tmp/")));
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource(delimiter = '|', textBlock = """
            ''                                                                   | no es un compose: está vacío o no es un mapa | vacío
            '- una lista'                                                        | no es un compose: está vacío o no es un mapa | una lista
            'version: \"3\"'                                                       | no declara services:                         | sin services
            'services: {otro: {image: x}}'                                       | no declara el servicio gotenberg             | sin gotenberg
            'services: {gotenberg: {command: [gotenberg]}}'                      | no dice su imagen, y es null                 | sin imagen
            'services: {gotenberg: {image: x, command: gotenberg}}'              | tiene que ser una lista, y es gotenberg      | orden en texto
            'services: {gotenberg: {image: x, command: [gotenberg, {a: b}]}}'    | lleva un argumento que no es texto           | argumento sin comillas
            """)
    @DisplayName("un compose al que le falta algo lo dice con su nombre, y no con un NullPointerException")
    void diceQueFalta(String texto, String mensaje, String caso) throws IOException {
        Path archivo = compose(texto);

        assertThatThrownBy(() -> GotenbergDelCompose.servicio(archivo))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("docker-compose.prueba.yaml")
                .hasMessageContaining(mensaje);
    }

    @Test
    @DisplayName("si no encuentra el compose subiendo desde el directorio de trabajo, lo dice")
    void sinCompose() {
        assertThatThrownBy(() -> GotenbergDelCompose.servicio("no-existe-" + System.nanoTime() + ".yaml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No se encontró no-existe-");
    }
}
