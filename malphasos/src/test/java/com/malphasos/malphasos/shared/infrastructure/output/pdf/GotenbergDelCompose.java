package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * El Gotenberg de las pruebas, arrancado como lo arranca producción (2026-12-11): la imagen y la orden del
 * servicio {@code gotenberg} se leen del {@code docker-compose.prod.yaml} de verdad, no se copian aquí. Así
 * las pruebas de los PDF convierten con lo mismo que el servidor —también la lista de lo que Chromium puede
 * cargar— y un cambio en el compose las alcanza sin tocarlas.
 *
 * <p>Los dos compose viven fuera del módulo, en la raíz del repositorio. Se buscan subiendo desde el
 * directorio de trabajo, como el realm en {@code RealmFixture}, porque la batería se lanza desde el módulo o
 * desde la raíz.
 */
public final class GotenbergDelCompose {

    public static final String DESARROLLO = "docker-compose.yaml";
    public static final String PRODUCCION = "docker-compose.prod.yaml";

    /** La imagen y la orden con que un compose arranca Gotenberg. */
    public record Servicio(String imagen, List<String> orden) {
    }

    private GotenbergDelCompose() {
    }

    /** Un contenedor de Gotenberg con la imagen y la orden de producción, sin arrancar. */
    public static GenericContainer<?> contenedor() {
        Servicio produccion = servicio(PRODUCCION);

        return new GenericContainer<>(produccion.imagen())
                .withCommand(produccion.orden().toArray(String[]::new))
                .withExposedPorts(3000)
                .waitingFor(Wait.forHttp("/health").forStatusCode(200));
    }

    /** El servicio {@code gotenberg} de uno de los dos compose. */
    public static Servicio servicio(String compose) {
        return servicio(encontrar(compose));
    }

    /**
     * Las claves del servicio {@code gotenberg} de uno de los dos compose —{@code image}, {@code command}…—,
     * para lo que el contenedor de las pruebas no copia: Gotenberg lee sus opciones también de variables de
     * entorno, y un {@code environment:} cambiaría el servidor sin cambiar la orden que se prueba.
     */
    public static java.util.Set<String> claves(String compose) {
        return java.util.Set.copyOf(gotenberg(encontrar(compose)).keySet());
    }

    /** El servicio {@code gotenberg} del compose que está en ese archivo. */
    static Servicio servicio(Path archivo) {
        String compose = archivo.getFileName().toString();
        Map<String, Object> gotenberg = gotenberg(archivo);
        Object orden = gotenberg.get("command");
        if (!(orden instanceof List<?> lista)) {
            // En forma de texto, el compose la partiría con su propio intérprete: aquí no se adivina.
            throw new IllegalStateException(
                    "La orden de gotenberg en " + compose + " tiene que ser una lista, y es " + orden);
        }

        for (Object argumento : lista) {
            // Sin comillas, «--chromium-allow-list=^data:» es una clave de YAML y no un texto: el compose lo
            // rechaza, y aquí se habría convertido en «{...}» sin avisar.
            if (!(argumento instanceof String)) {
                throw new IllegalStateException("La orden de gotenberg en " + compose
                        + " lleva un argumento que no es texto —¿faltan comillas?—: " + argumento);
            }
        }

        if (!(gotenberg.get("image") instanceof String imagen)) {
            throw new IllegalStateException(
                    "El servicio gotenberg de " + compose + " no dice su imagen, y es " + gotenberg.get("image"));
        }

        return new Servicio(imagen, lista.stream().map(String.class::cast).toList());
    }

    /**
     * Lo que el compose dice del servicio {@code gotenberg}, tal cual. Un compose vacío, sin {@code services:}
     * o sin el servicio no es un {@code NullPointerException}: se dice qué le falta.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> gotenberg(Path archivo) {
        String compose = archivo.getFileName().toString();
        Object leido;
        try (Reader texto = Files.newBufferedReader(archivo)) {
            leido = new Yaml(new SafeConstructor(new LoaderOptions())).load(texto);
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
        if (!(leido instanceof Map<?, ?> raiz)) {
            throw new IllegalStateException(compose + " no es un compose: está vacío o no es un mapa");
        }
        if (!(raiz.get("services") instanceof Map<?, ?> servicios)) {
            throw new IllegalStateException(compose + " no declara services:");
        }
        if (!(servicios.get("gotenberg") instanceof Map<?, ?> gotenberg)) {
            throw new IllegalStateException(compose + " no declara el servicio gotenberg");
        }

        return (Map<String, Object>) gotenberg;
    }

    private static Path encontrar(String compose) {
        Path directorio = Path.of("").toAbsolutePath();
        while (directorio != null) {
            Path candidato = directorio.resolve(compose);
            if (Files.isRegularFile(candidato)) {
                return candidato;
            }
            directorio = directorio.getParent();
        }

        throw new IllegalStateException(
                "No se encontró " + compose + " subiendo desde " + Path.of("").toAbsolutePath());
    }
}
