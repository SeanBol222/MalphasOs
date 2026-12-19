package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * El hijo lanzado desde el JAR de Spring Boot, como en producción (V77): con el {@code PropertiesLauncher} del propio
 * JAR y {@code -Dloader.main}. Necesita el JAR empaquetado en {@code target/} con el hijo de este código: corre tras
 * {@code ./mvnw package -DskipTests}, y si no está se salta diciéndolo en el informe de Surefire. La ubicación con la
 * que se detecta el JAR, {@code jar:nested:/ruta/app.jar/!BOOT-INF/classes/!/}, es la que da Spring Boot 4.1.1 a las
 * clases de la aplicación dentro del JAR: se comprobó a mano lanzando el JAR con su {@code PropertiesLauncher}.
 */
class CertificateInspectionFromJarTest {

    private static Path jar;

    private static final String CLASE_DEL_HIJO =
            IsolatedCertificateInspector.HIJO.replace('.', '/') + ".class";

    /**
     * El JAR de este código: entre los {@code malphasos-*.jar} de {@code target/} —puede haber de otras versiones—,
     * el más nuevo cuyo hijo es byte a byte el que acaba de compilarse. Se mira en cada prueba y no en un
     * {@code @BeforeAll}, para que sin JAR Surefire la cuente como saltada, con el motivo en el informe.
     */
    @BeforeEach
    void elJar() throws IOException {
        byte[] compilado = Files.readAllBytes(Path.of("target", "classes", CLASE_DEL_HIJO));
        List<Path> candidatos;
        try (Stream<Path> archivos = Files.list(Path.of("target"))) {
            candidatos = archivos.filter(archivo -> archivo.getFileName().toString().matches("malphasos-.*\\.jar"))
                    .sorted(Comparator.comparing(CertificateInspectionFromJarTest::modificado).reversed())
                    .toList();
        }
        jar = null;
        for (Path candidato : candidatos) {
            try (ZipFile zip = new ZipFile(candidato.toFile())) {
                ZipEntry hijo = zip.getEntry("BOOT-INF/classes/" + CLASE_DEL_HIJO);
                if (hijo != null && Arrays.equals(zip.getInputStream(hijo).readAllBytes(), compilado)) {
                    assertThat(zip.getEntry(IsolatedCertificateInspector.LANZADOR_DEL_JAR.replace('.', '/') + ".class"))
                            .as("el JAR de Spring Boot lleva su PropertiesLauncher").isNotNull();
                    jar = candidato;
                    break;
                }
            } catch (ZipException noEsUnJar) {
                // Un archivo con nombre de JAR que no lo es: no es el de este código.
            }
        }
        assumeTrue(jar != null, () -> "SALTADA: ningún JAR de target/ lleva el hijo recién compilado ("
                + candidatos.stream().map(candidato -> candidato.getFileName().toString()).toList()
                + "); ./mvnw package -DskipTests y vuelva a correrla");
    }

    private static FileTime modificado(Path archivo) {
        try {
            return Files.getLastModifiedTime(archivo);
        } catch (IOException sinFecha) {
            return FileTime.fromMillis(0);
        }
    }

    private static IsolatedCertificateInspector inspectorDelJar() {
        String ubicacion = "jar:nested:" + jar.toAbsolutePath().toUri().getRawPath() + "/!BOOT-INF/classes/!/";
        Optional<List<String>> lanzamiento = IsolatedCertificateInspector.lanzamiento(
                ProcessHandle.current().info().command().orElseThrow(), ubicacion, "", null);
        assertThat(lanzamiento).isPresent();
        assertThat(lanzamiento.orElseThrow()).contains(IsolatedCertificateInspector.LANZADOR_DEL_JAR);
        return new IsolatedCertificateInspector(256, Duration.ofSeconds(20), lanzamiento);
    }

    @Test
    @DisplayName("desde el JAR, el hijo cuenta las páginas, copia sin restricciones y rechaza una bomba")
    void desdeElJar() throws Exception {
        IsolatedCertificateInspector inspector = inspectorDelJar();

        assertThat(inspector.countPages(PdfDePrueba.conPaginas(3, "jar"))).isEqualTo(3);
        try (PDDocument copia = Loader.loadPDF(inspector.withoutRestrictions(
                PdfDePrueba.cifradoSinContrasenaDeApertura()))) {
            assertThat(copia.isEncrypted()).isFalse();
        }
        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.conFlujoDeObjetos(1024L * 1024 * 1024, "normal")))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }

    /** Un hijo falso con el mismo nombre que el de verdad, que contesta «abre, 7 páginas» sin mirar el PDF. */
    private static Path hijoFalso(Path carpeta) throws IOException {
        Path fuente = carpeta.resolve("fuente/" + IsolatedCertificateInspector.HIJO.replace('.', '/') + ".java");
        Files.createDirectories(fuente.getParent());
        Files.writeString(fuente, """
                package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

                public final class CertificateInspectionChild {
                    public static void main(String[] args) throws Exception {
                        java.io.DataOutputStream salida = new java.io.DataOutputStream(System.out);
                        salida.write(new byte[] {'M', 'C', 'I', '1'});
                        salida.writeByte(0);
                        salida.writeInt(7);
                        salida.writeByte(0);
                        salida.writeInt(0);
                        salida.flush();
                    }
                }
                """);
        Path clases = Files.createDirectories(carpeta.resolve("clases"));
        JavaCompiler compilador = ToolProvider.getSystemJavaCompiler();
        assertThat(compilador.run(null, null, null, "-d", clases.toString(), fuente.toString())).isZero();
        return clases;
    }

    @Test
    @DisplayName("un loader.properties plantado en la carpeta de trabajo del hijo no elige qué código corre")
    void unLoaderPropertiesPlantado(@TempDir Path carpeta) throws Exception {
        IsolatedCertificateInspector inspector = inspectorDelJar();
        Path clasesFalsas = hijoFalso(carpeta);
        Path plantado = inspector.directorioDeTrabajo().resolve("loader.properties");
        Files.writeString(plantado, "loader.path=" + clasesFalsas.toAbsolutePath() + "\n");
        try {
            assertThat(inspector.countPages(PdfDePrueba.conPaginas(1, "plantado"))).isEqualTo(1);
        } finally {
            Files.deleteIfExists(plantado);
        }
    }
}
