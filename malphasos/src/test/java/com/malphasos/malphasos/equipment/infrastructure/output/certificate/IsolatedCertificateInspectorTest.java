package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Abrir el PDF de un certificado (V77, R2) en un proceso aparte: páginas, cifrado, roto y bombas, con PDF inventados;
 * cada prueba lanza de verdad la JVM hija desde el classpath de las pruebas. Y lo que el padre comprueba sin lanzar
 * nada: el entorno del hijo, cómo se lanza y la respuesta como entrada no fiable.
 */
class IsolatedCertificateInspectorTest {

    private final IsolatedCertificateInspector inspector =
            new IsolatedCertificateInspector(256, Duration.ofSeconds(20));

    @Test
    @DisplayName("cuenta las páginas")
    void cuentaLasPaginas() {
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(1, "a"))).isEqualTo(1);
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(31, "b"))).isEqualTo(31);
    }

    @Test
    @DisplayName("uno que pide contraseña para abrirse no sirve")
    void conContrasena() {
        assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoConContrasena()))
                .isInstanceOf(CertificatePdfInvalidException.class)
                .hasMessageContaining("contraseña");
    }

    @Test
    @DisplayName("uno que abre sin contraseña pero con restricciones del dueño se acepta, con sus páginas")
    void conRestricciones() {
        assertThat(inspector.countPages(PdfDePrueba.cifradoSinContrasenaDeApertura())).isEqualTo(1);
    }

    @Test
    @DisplayName("para leerlo, uno con restricciones se copia sin ellas y con las mismas páginas")
    void sinRestriccionesParaLeer() throws Exception {
        byte[] original = PdfDePrueba.cifradoSinContrasenaDeApertura();

        byte[] copia = inspector.withoutRestrictions(original);

        assertThat(copia).isNotEqualTo(original);
        try (var documento = org.apache.pdfbox.Loader.loadPDF(copia)) {
            assertThat(documento.isEncrypted()).isFalse();
            assertThat(documento.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("uno sin restricciones se lee tal cual: la misma copia de bytes")
    void sinCifrarTalCual() {
        byte[] original = PdfDePrueba.conPaginas(2, "tal-cual");

        assertThat(inspector.withoutRestrictions(original)).isSameAs(original);
    }

    @Test
    @DisplayName("si la copia no se puede hacer, lo dice")
    void copiaImposible() {
        assertThatThrownBy(() -> inspector.withoutRestrictions(PdfDePrueba.cifradoConContrasena()))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("uno que empieza como PDF y está roto no se abre")
    void roto() {
        assertThatThrownBy(() -> inspector.countPages("%PDF-1.7\nesto no es un pdf".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("las páginas se cuentan recorriéndolas, no por el /Count que el archivo declara")
    void unCountQueMiente() {
        assertThat(inspector.countPages(PdfDePrueba.conCountFalso(31, 1))).isGreaterThan(30);
        assertThat(inspector.countPages(PdfDePrueba.conCountFalso(2, 500))).isEqualTo(2);
    }

    @Test
    @DisplayName("se deja de contar pasado el tope: basta saber que lo pasa")
    void seDetienePasadoElTope() {
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(40, "largo"))).isEqualTo(31);
    }

    @Test
    @DisplayName("abre un PDF a la vez: dos llamadas en paralelo terminan las dos")
    void unoALaVez() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(3, "paralelo");
        var hilos = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var futuros = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < 8; i++) {
                futuros.add(hilos.submit(() -> inspector.countPages(pdf)));
            }
            for (var futuro : futuros) {
                assertThat(futuro.get()).isEqualTo(3);
            }
            assertThatThrownBy(() -> inspector.countPages(PdfDePrueba.cifradoConContrasena()))
                    .isInstanceOf(CertificatePdfInvalidException.class);
            // Un fallo devuelve el permiso: la siguiente sigue abriendo.
            assertThat(inspector.countPages(pdf)).isEqualTo(3);
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    @DisplayName("una bomba de descompresión en el flujo de las páginas no se abre: el hijo se queda sin memoria")
    void bombaDeDescompresion() {
        byte[] bomba = PdfDePrueba.bombaDeDescompresion(1024L * 1024 * 1024);
        long inicio = System.nanoTime();

        assertThatThrownBy(() -> inspector.countPages(bomba)).isInstanceOf(CertificatePdfInvalidException.class);
        assertThatThrownBy(() -> inspector.withoutRestrictions(bomba)).isInstanceOf(CertificatePdfInvalidException.class);
        assertThat((System.nanoTime() - inicio) / 1_000_000_000L).isLessThan(30);
        // Y el inspector sigue abriendo: el semáforo se devolvió.
        assertThat(inspector.countPages(PdfDePrueba.conPaginas(2, "despues"))).isEqualTo(2);
    }

    @Test
    @DisplayName("un flujo de objetos que se infla poco, como el de un PDF normal, se abre")
    void flujoNormal() {
        byte[] pequena = PdfDePrueba.bombaDeDescompresion(1024 * 1024);

        assertThat(inspector.countPages(pequena)).isEqualTo(1);
    }

    @Test
    @DisplayName("los PDF que guarda PDFBox llevan flujos de objetos, y se abren")
    void pdfComprimido() {
        byte[] pdf = PdfDePrueba.conPaginas(30, "comprimido");

        assertThat(new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1)).contains("/ObjStm");
        assertThat(inspector.countPages(pdf)).isEqualTo(30);
    }

    @Test
    @DisplayName("un hijo que no termina a tiempo se mata, y el PDF no se puede abrir")
    void fueraDeTiempo() {
        IsolatedCertificateInspector conPrisa = new IsolatedCertificateInspector(256, Duration.ofMillis(1));
        long inicio = System.nanoTime();

        assertThatThrownBy(() -> conPrisa.countPages(PdfDePrueba.conPaginas(3, "lento")))
                .isInstanceOf(CertificatePdfInvalidException.class).hasMessageEndingWith("no se puede abrir");
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
    }

    /** No es un veredicto sobre el archivo: «ahora no», con cuándo volver a intentar. */
    private static void ahoraNo(ThrowingCallable llamada, long segundos) {
        assertThatThrownBy(llamada).isInstanceOfSatisfying(CertificateInspectionUnavailableException.class,
                ahoraNo -> assertThat(ahoraNo.segundosParaReintentar()).isEqualTo(segundos));
    }

    @Test
    @DisplayName("si no se sabe lanzar el hijo, no se abre nada en el proceso de la aplicación: se pide volver luego")
    void sinComoLanzarSeCierra() {
        IsolatedCertificateInspector sinLanzar = new IsolatedCertificateInspector(256, Duration.ofSeconds(20),
                Optional.empty());

        ahoraNo(() -> sinLanzar.countPages(PdfDePrueba.conPaginas(1, "a")),
                IsolatedCertificateInspector.REINTENTO_SI_NO_ARRANCA);
        ahoraNo(() -> sinLanzar.withoutRestrictions(PdfDePrueba.conPaginas(1, "a")),
                IsolatedCertificateInspector.REINTENTO_SI_NO_ARRANCA);
    }

    @Test
    @DisplayName("si el hijo no arranca, tampoco: se pide volver luego")
    void siNoArranca() {
        IsolatedCertificateInspector roto = new IsolatedCertificateInspector(256, Duration.ofSeconds(20),
                Optional.of(List.of("/no/existe/java", "-cp", "x", IsolatedCertificateInspector.HIJO)));

        ahoraNo(() -> roto.countPages(PdfDePrueba.conPaginas(1, "a")),
                IsolatedCertificateInspector.REINTENTO_SI_NO_ARRANCA);
    }

    @Nested
    class UnHijoQueSePortaMal {

        @Test
        @DisplayName("una copia de 30 MB por un PDF de 10 MB se rechaza sin leerla, y la lectura queda fallida")
        void copiaDeTreintaMegas() {
            IsolatedCertificateInspector conCopiaGrande =
                    HijosFalsos.inspector(HijosFalsos.ConCopiaGrande.class, Duration.ofSeconds(20));
            long inicio = System.nanoTime();

            assertThatThrownBy(() -> conCopiaGrande.withoutRestrictions(new byte[10 * 1024 * 1024]))
                    .isInstanceOf(CertificatePdfInvalidException.class)
                    .hasMessageEndingWith("no se pudo preparar para leerlo");
            assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        }

        @Test
        @DisplayName("un hijo que escribe sin parar se mata en cuanto pasa de lo que puede decir, no a los 20 s")
        void queNoCalla() {
            IsolatedCertificateInspector queNoCalla =
                    HijosFalsos.inspector(HijosFalsos.QueNoCalla.class, Duration.ofSeconds(20));
            long inicio = System.nanoTime();

            assertThatThrownBy(() -> queNoCalla.countPages(PdfDePrueba.conPaginas(1, "no-calla")))
                    .isInstanceOf(CertificatePdfInvalidException.class);
            assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        }
    }

    @Nested
    class LaCola {

        private final ExecutorService hilos = Executors.newCachedThreadPool();

        @AfterEach
        void cerrar() {
            hilos.shutdownNow();
        }

        private Future<?> ocupado(IsolatedCertificateInspector inspector) {
            return hilos.submit(() -> {
                try {
                    inspector.countPages(PdfDePrueba.conPaginas(1, "ocupa"));
                } catch (CertificatePdfInvalidException esperado) {
                    // El hijo dormido se mata a su tiempo: «no se puede abrir».
                }
            });
        }

        @Test
        @DisplayName("con cuatro esperando turno, el quinto se rechaza en el acto: volver tras el tiempo de un hijo")
        void colaLlena() throws Exception {
            IsolatedCertificateInspector dormido = HijosFalsos.inspector(HijosFalsos.QueDuerme.class,
                    Duration.ofSeconds(1), Duration.ofSeconds(30), 4);
            List<Future<?>> enMarcha = new java.util.ArrayList<>();
            enMarcha.add(ocupado(dormido));
            Thread.sleep(300);
            for (int i = 0; i < 4; i++) {
                enMarcha.add(ocupado(dormido));
            }
            Thread.sleep(300);
            long inicio = System.nanoTime();

            ahoraNo(() -> dormido.countPages(PdfDePrueba.conPaginas(1, "quinto")), 1);
            assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(200);
            for (Future<?> uno : enMarcha) {
                uno.get(30, TimeUnit.SECONDS);
            }
        }

        @Test
        @DisplayName("quien espera turno más de lo que toca se va: volver tras el tiempo de un hijo")
        void esperaDemasiado() throws Exception {
            IsolatedCertificateInspector dormido = HijosFalsos.inspector(HijosFalsos.QueDuerme.class,
                    Duration.ofSeconds(3), Duration.ofMillis(300), 4);
            Future<?> primero = ocupado(dormido);
            Thread.sleep(300);
            long inicio = System.nanoTime();

            ahoraNo(() -> dormido.countPages(PdfDePrueba.conPaginas(1, "segundo")), 3);
            assertThat((System.nanoTime() - inicio) / 1_000_000L).isBetween(250L, 2_000L);
            primero.get(30, TimeUnit.SECONDS);
        }
    }

    @Nested
    class ElEntornoDelHijo {

        private final Path carpeta = Path.of("/tmp");

        @Test
        @DisplayName("la clave de la API de lectura no llega al hijo, ni las opciones de la JVM de la aplicación")
        void sinClave() {
            Map<String, String> aplicacion = Map.of("ANTHROPIC_API_KEY", "sk-ant-inventada", "JAVA_TOOL_OPTIONS",
                    "-Xmx8g", "SPRING_DATASOURCE_PASSWORD", "inventada", "PATH", "/usr/bin", "TZ", "America/Bogota");

            ProcessBuilder proceso = IsolatedCertificateInspector.proceso(List.of("java"), aplicacion, carpeta);

            assertThat(proceso.environment()).containsExactly(Map.entry("TZ", "America/Bogota"));
            assertThat(proceso.redirectError()).isEqualTo(ProcessBuilder.Redirect.DISCARD);
        }

        @Test
        @DisplayName("con el entorno real de esta JVM, el hijo solo recibe lo permitido")
        void conElEntornoReal() {
            ProcessBuilder proceso = IsolatedCertificateInspector.proceso(List.of("java"), System.getenv(), carpeta);

            assertThat(proceso.environment().keySet()).isSubsetOf(IsolatedCertificateInspector.ENTORNO_PERMITIDO)
                    .doesNotContain("ANTHROPIC_API_KEY");
        }

        @Test
        @DisplayName("el hijo lleva su tope de memoria y muere si se le acaba, sin shell de por medio")
        void elComando() {
            List<String> comando = inspector.comando(true, carpeta);

            assertThat(comando.get(0)).endsWith("java");
            assertThat(comando).contains("-Xmx256m", "-XX:+ExitOnOutOfMemoryError", IsolatedCertificateInspector.HIJO,
                    "-XX:MaxMetaspaceSize=64m", "-XX:MaxDirectMemorySize=16m", "-XX:ReservedCodeCacheSize=16m",
                    "-XX:ActiveProcessorCount=1", "-XX:-CreateCoredumpOnCrash", "-XX:ErrorFile=/dev/null");
            assertThat(comando.get(comando.size() - 1)).isEqualTo(CertificateInspectionChild.COPIA);
            assertThat(comando.get(comando.size() - 2)).as("el tiempo del hijo, un segundo más que el del padre")
                    .isEqualTo("21000");
            assertThat(inspector.comando(false, carpeta)).doesNotContain(CertificateInspectionChild.COPIA);
        }
    }

    @Nested
    class LaCarpetaDeTrabajo {

        @Test
        @DisplayName("es privada: solo del usuario de la aplicación, y no es la carpeta temporal compartida")
        void privada() throws Exception {
            Path carpeta = inspector.directorioDeTrabajo();

            assertThat(Files.getPosixFilePermissions(carpeta)).isEqualTo(PosixFilePermissions.fromString("rwx------"));
            assertThat(carpeta).isNotEqualTo(Path.of(System.getProperty("java.io.tmpdir")));
            assertThat(inspector.directorioDeTrabajo()).isEqualTo(carpeta);
        }

        @Test
        @DisplayName("si desaparece o alguien la abre a otros, se crea otra, y el hijo sigue abriendo")
        void seRehace() throws Exception {
            Path primera = inspector.directorioDeTrabajo();
            Files.setPosixFilePermissions(primera, PosixFilePermissions.fromString("rwxrwxrwx"));
            Path segunda = inspector.directorioDeTrabajo();
            Files.delete(segunda);
            Path tercera = inspector.directorioDeTrabajo();

            assertThat(segunda).isNotEqualTo(primera);
            assertThat(tercera).isNotEqualTo(segunda).isDirectory();
            assertThat(inspector.countPages(PdfDePrueba.conPaginas(2, "otra-carpeta"))).isEqualTo(2);
            Files.delete(primera);
        }

        @Test
        @DisplayName("desde el JAR, el lanzador se fija a esa carpeta y solo lee su configuración de dentro del JAR")
        void elLanzadorNoLeeLaCarpeta() throws Exception {
            IsolatedCertificateInspector delJar = new IsolatedCertificateInspector(256, Duration.ofSeconds(20),
                    Optional.of(List.of("java", "-cp", "/app/app.jar",
                            "-Dloader.main=" + IsolatedCertificateInspector.HIJO,
                            IsolatedCertificateInspector.LANZADOR_DEL_JAR)));
            Path carpeta = delJar.directorioDeTrabajo();

            assertThat(delJar.comando(false, carpeta)).contains("-Dloader.home=" + carpeta,
                    "-Dloader.config.location=" + IsolatedCertificateInspector.CONFIGURACION_DEL_LANZADOR);
            assertThat(inspector.comando(false, carpeta)).noneMatch(parte -> parte.startsWith("-Dloader."));
        }
    }

    @Nested
    class ComoSeLanza {

        private final String java = ProcessHandle.current().info().command().orElseThrow();

        @Test
        @DisplayName("desde las clases sueltas, con el classpath de la aplicación hecho absoluto y sin entradas vacías")
        void desdeLasClases() throws Exception {
            String carpeta = Path.of("target", "classes").toUri().toString();

            String absoluto = Path.of("a.jar").toAbsolutePath() + ":" + Path.of("/b");

            assertThat(IsolatedCertificateInspector.lanzamiento(java, carpeta, "a.jar::/b:", null))
                    .contains(List.of(java, "-cp", absoluto, IsolatedCertificateInspector.HIJO));
        }

        @Test
        @DisplayName("desde el JAR de Spring Boot, con su PropertiesLauncher y loader.main")
        void desdeElJar(@TempDir Path carpeta) throws Exception {
            Path jar = Files.createFile(carpeta.resolve("app con espacio.jar"));
            String anidada = "jar:nested:" + jar.toUri().getRawPath() + "/!BOOT-INF/classes/!/";

            assertThat(IsolatedCertificateInspector.lanzamiento(java, anidada, "app.jar", null))
                    .contains(List.of(java, "-cp", jar.toString(), "-Dloader.main=" + IsolatedCertificateInspector.HIJO,
                            IsolatedCertificateInspector.LANZADOR_DEL_JAR));
        }

        @Test
        @DisplayName("un JAR anidado que no está en el disco, otra forma de cargar clases o ningún java: no se lanza")
        void loDemasSeCierra() throws Exception {
            String perdida = "jar:nested:/no/existe/app.jar/!BOOT-INF/classes/!/";
            String otra = "jar:file:/algo.jar!/";
            String carpeta = Path.of("target", "classes").toUri().toString();

            assertThat(IsolatedCertificateInspector.lanzamiento(java, perdida, "app.jar", null)).isEmpty();
            assertThat(IsolatedCertificateInspector.lanzamiento(java, otra, "app.jar", null)).isEmpty();
            assertThat(IsolatedCertificateInspector.lanzamiento(java, null, "app.jar", null)).isEmpty();
            assertThat(IsolatedCertificateInspector.lanzamiento("/no/existe/java", carpeta, "x", "/no/existe"))
                    .isEmpty();
            assertThat(IsolatedCertificateInspector.lanzamiento(java, carpeta, "", null)).isEmpty();
        }

        @Test
        @DisplayName("sin el comando del proceso, se usa el java de java.home")
        void conJavaHome() throws Exception {
            String carpeta = Path.of("target", "classes").toUri().toString();
            String javaHome = System.getProperty("java.home");

            assertThat(IsolatedCertificateInspector.lanzamiento(null, carpeta, "x", javaHome).orElseThrow().get(0))
                    .isEqualTo(Path.of(javaHome, "bin", "java").toString());
        }
    }

    @Nested
    class LaRespuestaDelHijo {

        private byte[] respuesta(int resultado, int paginas, int marcas, int largo, byte[] copia) throws Exception {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream datos = new DataOutputStream(bytes);
            datos.write(CertificateInspectionChild.MAGIA);
            datos.writeByte(resultado);
            datos.writeInt(paginas);
            datos.writeByte(marcas);
            datos.writeInt(largo);
            datos.write(copia);
            return bytes.toByteArray();
        }

        private void rota(byte[] salida, boolean conCopia) {
            assertThatThrownBy(() -> IsolatedCertificateInspector.leerRespuesta(salida, conCopia, 1000))
                    .isInstanceOf(IsolatedCertificateInspector.Fallo.class);
        }

        @Test
        @DisplayName("una respuesta bien formada se lee")
        void bienFormada() throws Exception {
            var leida = IsolatedCertificateInspector.leerRespuesta(respuesta(0, 30, 1, 3, new byte[] {1, 2, 3}), true,
                    1000);

            assertThat(leida.paginas()).isEqualTo(30);
            assertThat(leida.cifrado()).isTrue();
            assertThat(leida.copia()).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("se rechaza todo lo que no es exactamente el protocolo")
        void loDemasNo() throws Exception {
            byte[] buena = respuesta(0, 3, 0, 0, new byte[0]);
            byte[] sinMagia = buena.clone();
            sinMagia[0] = 'X';

            rota(new byte[0], false);
            rota(Arrays.copyOf(buena, buena.length - 1), false);
            rota(sinMagia, false);
            rota(respuesta(9, 3, 0, 0, new byte[0]), false);
            rota(respuesta(0, 0, 0, 0, new byte[0]), false);
            rota(respuesta(0, 32, 0, 0, new byte[0]), false);
            rota(respuesta(0, -1, 0, 0, new byte[0]), false);
            rota(respuesta(2, 3, 0, 0, new byte[0]), false);
            rota(respuesta(0, 3, 2, 0, new byte[0]), false);
            rota(respuesta(0, 3, 0, 1, new byte[] {1}), false);
            rota(respuesta(0, 3, 1, 1, new byte[] {1}), false);
            rota(respuesta(0, 3, 1, 0, new byte[0]), true);
            rota(respuesta(0, 3, 1, 5, new byte[] {1, 2}), true);
            rota(respuesta(0, 3, 1, 1, new byte[] {1, 2}), true);
            rota(respuesta(0, 3, 0, 0, new byte[] {7}), false);
        }

        @Test
        @DisplayName("la copia llega hasta el doble del PDF y un mega, y nunca pasa de 24 MB")
        void copiaDesmedida() throws Exception {
            int tope = 2 * 1000 + 1024 * 1024;
            assertThat(IsolatedCertificateInspector.leerRespuesta(respuesta(0, 3, 1, tope, new byte[tope]), true, 1000)
                    .copia()).hasSize(tope);
            rota(respuesta(0, 3, 1, tope + 1, new byte[tope + 1]), true);

            int veinteMegas = 20 * 1024 * 1024;
            int maxima = (int) IsolatedCertificateInspector.COPIA_MAXIMA;
            assertThat(IsolatedCertificateInspector.maximoDeCopia(veinteMegas)).isEqualTo(maxima);
            assertThatThrownBy(() -> IsolatedCertificateInspector.leerRespuesta(
                    respuesta(0, 3, 1, maxima + 1, new byte[0]), true, veinteMegas))
                    .isInstanceOf(IsolatedCertificateInspector.Fallo.class);
        }
    }

    @Nested
    class LaConfiguracion {

        private final CertificateReadingConfig config = new CertificateReadingConfig();

        @Test
        @DisplayName("vacías, como las pasan los compose, valen 256 MB y 20 s; lo que se pone llega al comando")
        void valores() {
            IsolatedCertificateInspector porDefecto = (IsolatedCertificateInspector) config.certificatePdfPort("", "");
            IsolatedCertificateInspector propio =
                    (IsolatedCertificateInspector) config.certificatePdfPort(" 300 ", "5");

            assertThat(porDefecto.comando(false, Path.of("/tmp"))).contains("-Xmx256m");
            assertThat(propio.comando(false, Path.of("/tmp"))).contains("-Xmx300m");
            assertThat(porDefecto.countPages(PdfDePrueba.conPaginas(2, "config"))).isEqualTo(2);
        }

        @Test
        @DisplayName("menos de 64 MB, un tiempo de cero o algo que no es un número no arrancan")
        void invalidos() {
            assertThatThrownBy(() -> config.certificatePdfPort("32", "")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> config.certificatePdfPort("mucha", ""))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> config.certificatePdfPort("", "0")).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
