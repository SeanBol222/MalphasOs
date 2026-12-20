package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bordes de la revisión del PDF en un proceso aparte (D15) que la segunda ronda completa encontró sin prueba (QA,
 * 2026-12-20). Los hijos falsos son clases de esta prueba; los PDF, inventados.
 */
class CertificateInspectionEdgesQaTest {

    private static final byte[] PDF = PdfDePrueba.conPaginas(1, "inventado");

    private static IsolatedCertificateInspector con(Class<?> hijo, Duration tiempo, Duration espera, int enCola) {
        return HijosFalsos.inspector(hijo, tiempo, espera, enCola);
    }

    private static void cabecera(OutputStream fuera, int resultado, int paginas) throws IOException {
        DataOutputStream salida = new DataOutputStream(new BufferedOutputStream(fuera));
        salida.write(CertificateInspectionChild.MAGIA);
        salida.writeByte(resultado);
        salida.writeInt(paginas);
        salida.writeByte(0);
        salida.writeInt(0);
        salida.flush();
    }

    @Test
    @DisplayName("el hijo corre en la carpeta privada, no en la de la aplicación")
    void enSuCarpeta(@TempDir Path carpeta) {
        ProcessBuilder constructor = IsolatedCertificateInspector.proceso(List.of("java"), Map.of(), carpeta);

        assertThat(constructor.directory()).isEqualTo(carpeta.toFile());
    }

    @Test
    @DisplayName("una carpeta de otro dueño no es privada aunque tenga rwx------")
    void otroDueno(@TempDir Path padre) throws Exception {
        Path carpeta = Files.createDirectory(padre.resolve("privada"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        UserPrincipal root = carpeta.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName("root");

        assertThat(IsolatedCertificateInspector.esPrivada(carpeta, Files.getOwner(carpeta))).isTrue();
        assertThat(IsolatedCertificateInspector.esPrivada(carpeta, root)).isFalse();
    }

    @Test
    @DisplayName("si el hijo dice que el PDF no tiene páginas, no se acepta")
    void sinPaginas() {
        assertThatThrownBy(() -> con(SinPaginas.class, Duration.ofSeconds(20), Duration.ofSeconds(40), 4)
                .countPages(PDF)).isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("una salida rota con salida 0 no se cree")
    void salidaRota() {
        assertThatThrownBy(() -> con(SalidaRota.class, Duration.ofSeconds(20), Duration.ofSeconds(40), 4)
                .countPages(PDF)).isInstanceOf(CertificatePdfInvalidException.class);
    }

    @Test
    @DisplayName("si la salida no termina aunque el hijo salió, no se espera para siempre ni se cree")
    void salidaSinFin() {
        long inicio = System.nanoTime();

        assertThatThrownBy(() -> con(ConNieto.class, Duration.ofSeconds(20), Duration.ofSeconds(40), 4)
                .countPages(PDF)).isInstanceOf(CertificatePdfInvalidException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(8));
    }

    @Test
    @DisplayName("si se interrumpe la espera, el PDF no se cree y el hijo no queda vivo")
    void interrumpido() throws Exception {
        IsolatedCertificateInspector lento =
                con(HijosFalsos.QueDuerme.class, Duration.ofSeconds(20), Duration.ofSeconds(40), 4);
        AtomicReference<Throwable> lanzado = new AtomicReference<>();
        Thread hilo = new Thread(() -> {
            try {
                lento.countPages(PDF);
            } catch (Throwable e) {
                lanzado.set(e);
            }
        });

        hilo.start();
        Thread.sleep(1500);
        hilo.interrupt();
        hilo.join(10_000);

        assertThat(hilo.isAlive()).isFalse();
        assertThat(lanzado.get()).isInstanceOf(CertificatePdfInvalidException.class);
        Thread.sleep(300);
        assertThat(ProcessHandle.current().children().filter(ProcessHandle::isAlive).count()).isZero();
    }

    @Test
    @DisplayName("el que se rechaza con la cola llena sale de la cola: después se vuelve a admitir")
    void laColaNoSeLlenaSola() throws Exception {
        IsolatedCertificateInspector inspector =
                con(HijosFalsos.QueDuerme.class, Duration.ofSeconds(1), Duration.ofSeconds(10), 1);
        ExecutorService hilos = Executors.newFixedThreadPool(3);
        try {
            Future<?> primero = hilos.submit(() -> captura(() -> inspector.countPages(PDF)));
            Thread.sleep(300);
            Future<?> segundo = hilos.submit(() -> captura(() -> inspector.countPages(PDF)));
            Thread.sleep(300);
            Object tercero = hilos.submit(() -> captura(() -> inspector.countPages(PDF))).get(5, TimeUnit.SECONDS);
            primero.get(10, TimeUnit.SECONDS);
            segundo.get(10, TimeUnit.SECONDS);

            assertThat(tercero).isInstanceOf(CertificateInspectionUnavailableException.class);
            assertThat(captura(() -> inspector.countPages(PDF))).isInstanceOf(CertificatePdfInvalidException.class);
        } finally {
            hilos.shutdownNow();
        }
    }

    private static Object captura(Runnable llamada) {
        try {
            llamada.run();
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }

    @Test
    @DisplayName("con un tope de menos de un segundo, el Retry-After es 1, nunca 0")
    void retryAfterAlMenosUno() {
        assertThatThrownBy(() -> con(HijosFalsos.QueDuerme.class, Duration.ofMillis(500), Duration.ofSeconds(1), 0)
                .countPages(PDF)).isInstanceOfSatisfying(CertificateInspectionUnavailableException.class,
                        e -> assertThat(e.segundosParaReintentar()).isEqualTo(1));
    }

    @Test
    @DisplayName("un java que no se puede ejecutar se cambia por el de java.home")
    void elDeJavaHome() {
        String home = System.getProperty("java.home");

        Optional<List<String>> lanzamiento = IsolatedCertificateInspector.lanzamiento("/no/existe/java",
                "file:/clases/", System.getProperty("java.class.path"), home);

        assertThat(lanzamiento).hasValueSatisfying(
                comando -> assertThat(comando.getFirst()).isEqualTo(Path.of(home, "bin", "java").toString()));
    }

    @Test
    @DisplayName("un resultado desconocido, aunque traiga cero páginas, es una salida rota")
    void resultadoDesconocido() throws Exception {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        cabecera(salida, CertificateInspectionChild.SIN_PAGINAS + 1, 0);

        assertThatThrownBy(() -> IsolatedCertificateInspector.leerRespuesta(salida.toByteArray(), false, 1000))
                .isInstanceOf(IsolatedCertificateInspector.Fallo.class);
    }

    @Test
    @DisplayName("el hijo con argumentos que no son los suyos sale con 2 sin leer nada")
    void argumentosAjenos() throws Exception {
        for (List<String> argumentos : List.of(List.of("1000", "--otra"), List.of("1000", "--copia", "de-mas"))) {
            assertThat(hijo(argumentos, new byte[0])).isEqualTo(2);
        }
    }

    @Test
    @DisplayName("el hijo no lee más de 32 MB: con más, no responde")
    void entradaConTope() throws Exception {
        assertThat(hijo(List.of("20000"), new byte[CertificateInspectionChild.MAXIMO_ENTRADA + 1])).isNotZero();
    }

    private static int hijo(List<String> argumentos, byte[] entrada) throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        List<String> comando = new java.util.ArrayList<>(List.of(java, "-cp", System.getProperty("java.class.path"),
                IsolatedCertificateInspector.HIJO));
        comando.addAll(argumentos);
        Process proceso = new ProcessBuilder(comando).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Thread escritor = Thread.ofVirtual().start(() -> {
            try (OutputStream fuera = proceso.getOutputStream()) {
                fuera.write(entrada);
            } catch (IOException cerrado) {
                // el hijo dejó de leer
            }
        });
        Thread lector = Thread.ofVirtual().start(() -> {
            try {
                proceso.getInputStream().readAllBytes();
            } catch (IOException cerrado) {
                // nada
            }
        });
        if (!proceso.waitFor(30, TimeUnit.SECONDS)) {
            proceso.destroyForcibly();
            throw new AssertionError("el hijo no terminó");
        }
        escritor.join(5000);
        lector.join(5000);
        return proceso.exitValue();
    }

    @Test
    @DisplayName("un PDF sin páginas se responde SIN_PAGINAS")
    void pdfSinPaginas() throws Exception {
        ByteArrayOutputStream vacio = new ByteArrayOutputStream();
        try (PDDocument documento = new PDDocument()) {
            documento.save(vacio);
        }
        ByteArrayOutputStream salida = new ByteArrayOutputStream();

        CertificateInspectionChild.responder(vacio.toByteArray(), false, salida);

        assertThat(salida.toByteArray()[CertificateInspectionChild.MAGIA.length])
                .isEqualTo((byte) CertificateInspectionChild.SIN_PAGINAS);
    }

    @Test
    @DisplayName("el lector con IA no se construye con una clave en blanco")
    void claveEnBlanco() {
        assertThatThrownBy(() -> new ClaudeCertificateReaderAdapter("   ", "modelo", Duration.ofSeconds(5), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static final class SinPaginas {
        public static void main(String[] args) throws IOException {
            cabecera(System.out, CertificateInspectionChild.SIN_PAGINAS, 0);
        }
    }

    static final class SalidaRota {
        public static void main(String[] args) {
            System.out.print("hola");
            System.out.flush();
        }
    }

    static final class ConNieto {
        public static void main(String[] args) throws IOException {
            new ProcessBuilder("sleep", "8").redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
            System.exit(0);
        }
    }
}
