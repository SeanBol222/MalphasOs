package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Cómo arrancan Gotenberg los dos compose (2026-12-11). Las pruebas de los PDF usan la orden de producción
 * ({@link GotenbergDelCompose}); esta exige que desarrollo diga lo mismo, para que lo que se ve en local sea
 * lo que imprime el servidor, y que la lista de lo que Chromium puede cargar no se abra a la red.
 */
class GotenbergComposeTest {

    private static final String LISTA = "--chromium-allow-list=";

    @Test
    @DisplayName("desarrollo y producción arrancan Gotenberg con la misma imagen y la misma orden")
    void mismaOrden() {
        assertThat(GotenbergDelCompose.servicio(GotenbergDelCompose.DESARROLLO))
                .isEqualTo(GotenbergDelCompose.servicio(GotenbergDelCompose.PRODUCCION));
    }

    @Test
    @DisplayName("la lista de lo que Chromium carga es la página en /tmp y data:, sin ninguna dirección de red, con JavaScript")
    void soloLaPagina() {
        List<String> orden = GotenbergDelCompose.servicio(GotenbergDelCompose.PRODUCCION).orden();

        // Lo que alcanza de verdad lo prueba GotenbergNetworkIsolationTest; esto impide que alguien añada a
        // la lista una dirección de red sin que una prueba se entere. ^data: no abre nada en Gotenberg 8.38.1,
        // que no filtra data: —la letra y las imágenes cargan sin ella—: dice que es lo único más que la página
        // necesita, y la mantiene cargando si una versión futura empieza a filtrarlo.
        assertThat(orden.stream()
                        .filter(argumento -> argumento.startsWith(LISTA))
                        .map(argumento -> argumento.substring(LISTA.length())))
                .containsExactlyInAnyOrder("^file:///tmp/", "^data:");
        // El informe técnico se pagina con JavaScript: apagarlo lo rompería sin que el PDF fallara.
        assertThat(orden).noneMatch(argumento -> argumento.startsWith("--chromium-disable-javascript"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {GotenbergDelCompose.DESARROLLO, GotenbergDelCompose.PRODUCCION})
    @DisplayName("Gotenberg no recibe variables de entorno: CHROMIUM_ALLOW_LIST y las demás se saltarían la orden (2026-12-11)")
    void sinVariablesDeEntorno(String compose) {
        // Gotenberg lee cada opción también de una variable —CHROMIUM_ALLOW_LIST, CHROMIUM_DENY_LIST…—, y las
        // pruebas arrancan su contenedor con la imagen y la orden, no con el entorno. Una variable en el compose
        // cambiaría lo que el servidor carga sin que ninguna prueba lo viera: no se pone, y si hiciera falta,
        // GotenbergDelCompose tendría que copiarla antes de quitar esta prueba.
        assertThat(GotenbergDelCompose.claves(compose)).contains("image", "command")
                .doesNotContain("environment", "env_file");
    }
}
