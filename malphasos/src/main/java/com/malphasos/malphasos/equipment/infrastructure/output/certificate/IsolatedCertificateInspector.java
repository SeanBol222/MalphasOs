package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;

/**
 * Revisa el PDF de un certificado en un proceso aparte (V77, R2): cuenta sus páginas, dice si pide contraseña y hace la
 * copia sin restricciones del dueño para la lectura. <b>La aplicación nunca abre con PDFBox, en su propio proceso, un
 * PDF que no generó ella</b>: una bomba de descompresión —unos megas que PDFBox infla a gigas en memoria al abrirlo—
 * se come la memoria de {@link CertificateInspectionChild}, una JVM corta con un tope de memoria y de tiempo, que muere
 * sin tocar la de la aplicación.
 *
 * <p>El hijo se lanza con el mismo {@code java} que corre la aplicación, sin shell, con el entorno vacío —salvo la
 * zona horaria y el idioma: <b>la clave de la API de lectura no llega nunca al hijo</b>, ni las opciones de la JVM de
 * la aplicación—, con su error estándar tirado y el PDF por la entrada estándar. Lo que contesta se lee como lo que es,
 * una entrada no fiable: tamaño acotado, protocolo exacto y páginas de 1 a 31. Cualquier fallo —no termina a tiempo,
 * se queda sin memoria, sale con otro código, contesta algo roto o demasiado grande— es «un PDF que no se puede
 * abrir», con una línea de registro que dice solo el motivo.
 *
 * <p><b>De dónde se lanza</b>: desde las clases sueltas (las pruebas, {@code mvn spring-boot:run}), con el classpath
 * de la aplicación; desde el JAR de Spring Boot (producción, {@code java -jar app.jar}), con el lanzador de Spring Boot
 * que sabe leer las bibliotecas anidadas, {@code PropertiesLauncher}, y {@code -Dloader.main}. Si no se reconoce
 * ninguno de los dos, no se abre nada: todas las subidas se rechazan diciendo que se intente más tarde, y el registro
 * lo dice al arrancar. Nunca se vuelve a abrir el PDF en el proceso de la aplicación.
 *
 * <p>Se revisa un PDF a la vez: cada hijo pide su memoria, y dos a la vez sumarían. La cola tiene tope: cuatro
 * esperando como mucho, y nadie espera más del doble del tiempo máximo de un hijo.
 */
@Slf4j
public class IsolatedCertificateInspector implements CertificatePdfPort {

    static final String HIJO = CertificateInspectionChild.class.getName();
    static final String LANZADOR_DEL_JAR = "org.springframework.boot.loader.launch.PropertiesLauncher";

    /** Un recurso de la raíz del JAR que no existe: el lanzador no lee configuración de ningún otro sitio. */
    static final String CONFIGURACION_DEL_LANZADOR =
            "classpath:/META-INF/malphasos-sin-configuracion-del-lanzador.properties";

    /** Lo único del entorno de la aplicación que pasa al hijo: nada que sea un secreto ni una opción de la JVM. */
    static final Set<String> ENTORNO_PERMITIDO = Set.of("TZ", "LANG", "LC_ALL");

    /** El hijo que se queda sin memoria sale con este código ({@code -XX:+ExitOnOutOfMemoryError}). */
    static final int SALIDA_SIN_MEMORIA = 3;

    private static final String NO_SE_ABRE = "no se puede abrir";
    private static final String NO_SE_PREPARA = "no se pudo preparar para leerlo";
    /** Cuándo volver a intentar si el hijo no arrancó: poco, porque suele ser un momento sin memoria. */
    static final long REINTENTO_SI_NO_ARRANCA = 10;

    /** Cuántos pueden esperar turno a la vez; el siguiente se rechaza en el acto. */
    static final int MAXIMO_EN_COLA = 4;

    private final int memoriaMb;
    private final Duration tiempo;
    private final Optional<List<String>> lanzamiento;
    private final Duration espera;
    private final int maximoEnCola;
    private final Semaphore unoALaVez = new Semaphore(1, true);
    private final AtomicInteger esperando = new AtomicInteger();
    private volatile Path directorio;
    private volatile UserPrincipal dueno;

    public IsolatedCertificateInspector(int memoriaMb, Duration tiempo) {
        this(memoriaMb, tiempo, lanzamiento(
                ProcessHandle.current().info().command().orElse(null),
                ubicacionDelHijo(),
                System.getProperty("java.class.path"),
                System.getProperty("java.home")));
        log.info("Revisión de PDF de certificados: en un proceso aparte, {} MB y {} s; se lanza {}", memoriaMb,
                tiempo.toSeconds(), lanzamiento.map(comando -> comando.contains(LANZADOR_DEL_JAR) ? "desde el JAR"
                        : "desde las clases").orElse("de ninguna manera: se rechazará toda subida"));
        if (lanzamiento.isEmpty()) {
            log.error("Revisión de PDF de certificados: no se reconoce cómo se ejecuta la aplicación; no se abrirá "
                    + "ningún PDF de certificado");
        }
    }

    IsolatedCertificateInspector(int memoriaMb, Duration tiempo, Optional<List<String>> lanzamiento) {
        this(memoriaMb, tiempo, tiempo.multipliedBy(2), MAXIMO_EN_COLA, lanzamiento);
    }

    IsolatedCertificateInspector(int memoriaMb, Duration tiempo, Duration espera, int maximoEnCola,
            Optional<List<String>> lanzamiento) {
        this.memoriaMb = memoriaMb;
        this.tiempo = tiempo;
        this.espera = espera;
        this.maximoEnCola = maximoEnCola;
        this.lanzamiento = lanzamiento;
        try {
            directorioDeTrabajo();
        } catch (IOException sinCarpeta) {
            log.error("Revisión de PDF de certificados: no se pudo crear su carpeta de trabajo; se intentará al subir");
        }
    }

    /**
     * La carpeta de trabajo del hijo: vacía, propia y solo del usuario de la aplicación ({@code rwx------}), creada
     * con un nombre al azar. No es la carpeta temporal compartida porque el lanzador de Spring Boot busca su
     * configuración en la carpeta de trabajo, y quien pudiera escribir ahí elegiría qué código corre el hijo. Si
     * desaparece, o deja de ser una carpeta propia y privada, se crea otra.
     */
    Path directorioDeTrabajo() throws IOException {
        Path actual = directorio;
        if (actual != null && esPrivada(actual, dueno)) {
            return actual;
        }
        synchronized (this) {
            if (directorio != null && esPrivada(directorio, dueno)) {
                return directorio;
            }
            Path nueva = Files.createTempDirectory("malphasos-revision-pdf-",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            nueva.toFile().deleteOnExit();
            dueno = Files.getOwner(nueva, LinkOption.NOFOLLOW_LINKS);
            directorio = nueva;
            return nueva;
        }
    }

    static boolean esPrivada(Path carpeta, UserPrincipal dueno) {
        try {
            return Files.isDirectory(carpeta, LinkOption.NOFOLLOW_LINKS)
                    && Files.getOwner(carpeta, LinkOption.NOFOLLOW_LINKS).equals(dueno)
                    && Files.getPosixFilePermissions(carpeta, LinkOption.NOFOLLOW_LINKS)
                            .equals(PosixFilePermissions.fromString("rwx------"));
        } catch (IOException | UnsupportedOperationException noSeSabe) {
            return false;
        }
    }

    @Override
    public int countPages(byte[] pdf) {
        Respuesta respuesta = revisar(pdf, false, NO_SE_ABRE);
        return switch (respuesta.resultado()) {
            case CertificateInspectionChild.ABRE -> respuesta.paginas();
            case CertificateInspectionChild.PIDE_CONTRASENA -> rechazo("PIDE_CONTRASENA",
                    "pide contraseña para abrirse");
            case CertificateInspectionChild.SIN_PAGINAS -> rechazo("SIN_PAGINAS", "no tiene páginas");
            default -> rechazo("ROTO", NO_SE_ABRE);
        };
    }

    /** Sin cifrar, tal cual; con restricciones del dueño, la copia sin ellas que hizo el hijo. */
    @Override
    public byte[] withoutRestrictions(byte[] pdf) {
        Respuesta respuesta = revisar(pdf, true, NO_SE_PREPARA);
        if (respuesta.resultado() != CertificateInspectionChild.ABRE) {
            return rechazo("NO_SE_PREPARA", NO_SE_PREPARA);
        }
        return respuesta.cifrado() ? respuesta.copia() : pdf;
    }

    private Respuesta revisar(byte[] pdf, boolean conCopia, String motivo) {
        if (lanzamiento.isEmpty()) {
            log.error("Un PDF de certificado no se revisó: NO_SE_SABE_LANZAR");
            throw new CertificateInspectionUnavailableException(REINTENTO_SI_NO_ARRANCA);
        }
        esperarTurno();
        try {
            return enUnHijo(pdf, conCopia);
        } catch (Fallo fallo) {
            if (fallo.codigo.equals("NO_ARRANCA")) {
                log.error("Un PDF de certificado no se revisó: {}", fallo.codigo);
                throw new CertificateInspectionUnavailableException(REINTENTO_SI_NO_ARRANCA);
            }
            log.warn("Un PDF de certificado no se abre: {}", fallo.codigo);
            throw new CertificatePdfInvalidException(motivo);
        } finally {
            unoALaVez.release();
        }
    }

    /**
     * El turno para lanzar un hijo, que es uno a la vez: con más de {@link #MAXIMO_EN_COLA} esperando se rechaza en el
     * acto ({@code COLA_LLENA}), y quien espera más del doble del tiempo máximo de un hijo se va ({@code ESPERA}). Los
     * dos son un 503 con cuándo volver a intentar, no un veredicto sobre el archivo: el PDF puede estar bien.
     */
    private void esperarTurno() {
        if (esperando.incrementAndGet() > maximoEnCola) {
            esperando.decrementAndGet();
            throw masTarde("COLA_LLENA");
        }
        try {
            if (!unoALaVez.tryAcquire(espera.toMillis(), TimeUnit.MILLISECONDS)) {
                throw masTarde("ESPERA");
            }
        } catch (InterruptedException interrumpido) {
            Thread.currentThread().interrupt();
            throw masTarde("ESPERA");
        } finally {
            esperando.decrementAndGet();
        }
    }

    /** La cola llena o la espera acabada: se vuelve a intentar cuando habrá terminado la revisión en curso. */
    private CertificateInspectionUnavailableException masTarde(String codigo) {
        log.warn("Un PDF de certificado no se revisó: {}", codigo);
        return new CertificateInspectionUnavailableException(Math.max(1, tiempo.toSeconds()));
    }

    private static <T> T rechazo(String codigo, String motivo) {
        log.warn("Un PDF de certificado no se abre: {}", codigo);
        throw new CertificatePdfInvalidException(motivo);
    }

    private Respuesta enUnHijo(byte[] pdf, boolean conCopia) throws Fallo {
        Process hijo;
        try {
            Path carpeta = directorioDeTrabajo();
            hijo = proceso(comando(conCopia, carpeta), System.getenv(), carpeta).start();
        } catch (IOException | RuntimeException noArranca) {
            throw new Fallo("NO_ARRANCA");
        }
        try {
            Thread.ofVirtual().start(() -> escribir(hijo, pdf));
            Lectura lectura = new Lectura(hijo, conCopia, pdf.length);
            Thread lector = Thread.ofVirtual().start(lectura);

            if (!hijo.waitFor(tiempo.toMillis(), TimeUnit.MILLISECONDS)) {
                hijo.destroyForcibly();
                throw new Fallo("TIEMPO");
            }
            if (!lector.join(Duration.ofSeconds(5))) {
                throw new Fallo("SALIDA_SIN_FIN");
            }
            // Sin memoria, la JVM del hijo escribe su aviso en la salida: ese motivo va antes que la salida rota.
            int salida = hijo.exitValue();
            if (salida == SALIDA_SIN_MEMORIA) {
                throw new Fallo("SIN_MEMORIA");
            }
            if (lectura.fallo != null) {
                throw new Fallo(lectura.fallo);
            }
            if (salida != 0) {
                throw new Fallo("SALIO_CON_" + salida);
            }
            return lectura.respuesta;
        } catch (InterruptedException interrumpido) {
            Thread.currentThread().interrupt();
            throw new Fallo("INTERRUMPIDO");
        } finally {
            if (hijo.isAlive()) {
                hijo.destroyForcibly();
            }
        }
    }

    private static void escribir(Process hijo, byte[] pdf) {
        try (OutputStream entrada = hijo.getOutputStream()) {
            entrada.write(pdf);
        } catch (IOException muerto) {
            // El hijo terminó antes de leerlo todo: lo dice su código de salida.
        }
    }

    /** Lo más que se admite de la copia sin restricciones; una mayor no cabría en una petición a la API de lectura. */
    static final long COPIA_MAXIMA = 24L * 1024 * 1024;

    /** La copia más grande que se admite: el doble del PDF y un mega, y nunca más de {@link #COPIA_MAXIMA}. */
    static long maximoDeCopia(int largoDelPdf) {
        return Math.min(2L * largoDelPdf + 1024 * 1024, COPIA_MAXIMA);
    }

    /**
     * El comando del hijo. Desde el JAR, el lanzador de Spring Boot se fija a la carpeta privada
     * ({@code loader.home}) y lee su configuración solo de dentro del JAR ({@code loader.config.location}, un recurso
     * que no existe): si no, cargaría un {@code loader.properties} de la carpeta de trabajo, y su {@code loader.path}
     * iría por delante de las clases del propio JAR.
     */
    List<String> comando(boolean conCopia, Path carpeta) {
        List<String> comando = new ArrayList<>();
        List<String> base = lanzamiento.orElseThrow();
        comando.add(base.get(0));
        comando.add("-Xmx" + memoriaMb + "m");
        comando.add("-Xss1m");
        comando.add("-XX:+UseSerialGC");
        comando.add("-XX:TieredStopAtLevel=1");
        comando.add("-XX:+ExitOnOutOfMemoryError");
        comando.add("-XX:-UsePerfData");
        // Lo que no es el montón también con tope, un solo procesador, y sin volcados ni informes de error en disco.
        comando.add("-XX:MaxMetaspaceSize=64m");
        comando.add("-XX:MaxDirectMemorySize=16m");
        comando.add("-XX:ReservedCodeCacheSize=16m");
        comando.add("-XX:ActiveProcessorCount=1");
        comando.add("-XX:-CreateCoredumpOnCrash");
        comando.add("-XX:ErrorFile=/dev/null");
        comando.add("-Djava.awt.headless=true");
        if (base.contains(LANZADOR_DEL_JAR)) {
            comando.add("-Dloader.home=" + carpeta.toAbsolutePath());
            comando.add("-Dloader.config.location=" + CONFIGURACION_DEL_LANZADOR);
        }
        comando.addAll(base.subList(1, base.size()));
        // El hijo se detiene solo un segundo después de que el padre lo mataría: si el padre muere, no queda vivo.
        comando.add(String.valueOf(tiempo.plusSeconds(1).toMillis()));
        if (conCopia) {
            comando.add(CertificateInspectionChild.COPIA);
        }
        return comando;
    }

    /** Sin shell, en su carpeta privada, con el error tirado y el entorno vacío salvo {@link #ENTORNO_PERMITIDO}. */
    static ProcessBuilder proceso(List<String> comando, Map<String, String> entornoDeLaAplicacion, Path carpeta) {
        ProcessBuilder constructor = new ProcessBuilder(comando);
        Map<String, String> entorno = constructor.environment();
        entorno.clear();
        entorno.putAll(entornoDelHijo(entornoDeLaAplicacion));
        constructor.directory(carpeta.toFile());
        constructor.redirectError(ProcessBuilder.Redirect.DISCARD);
        return constructor;
    }

    static Map<String, String> entornoDelHijo(Map<String, String> entornoDeLaAplicacion) {
        Map<String, String> entorno = new TreeMap<>();
        entornoDeLaAplicacion.forEach((clave, valor) -> {
            if (ENTORNO_PERMITIDO.contains(clave) && valor != null) {
                entorno.put(clave, valor);
            }
        });
        return entorno;
    }

    private static String ubicacionDelHijo() {
        try {
            return CertificateInspectionChild.class.getProtectionDomain().getCodeSource().getLocation().toString();
        } catch (RuntimeException sinUbicacion) {
            return null;
        }
    }

    /**
     * Cómo se lanza el hijo, o nada si no se reconoce cómo corre la aplicación. Las clases sueltas —una carpeta, o un
     * JAR normal— van con el classpath de la aplicación; el JAR de Spring Boot, cuyas clases se ven como
     * {@code jar:nested:/ruta/app.jar/!BOOT-INF/classes/!/}, con su {@code PropertiesLauncher}.
     */
    static Optional<List<String>> lanzamiento(String java, String ubicacion, String classpath, String javaHome) {
        String ejecutable = java;
        if ((ejecutable == null || !Files.isExecutable(Path.of(ejecutable))) && javaHome != null) {
            ejecutable = Path.of(javaHome, "bin", "java").toString();
        }
        if (ejecutable == null || !Files.isExecutable(Path.of(ejecutable)) || ubicacion == null) {
            return Optional.empty();
        }
        String elJava = ejecutable;
        if (ubicacion.startsWith("file:")) {
            if (classpath == null || classpath.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(List.of(elJava, "-cp", absoluto(classpath), HIJO));
        }
        return jarDeSpringBoot(ubicacion)
                .map(jar -> List.of(elJava, "-cp", jar.toString(), "-Dloader.main=" + HIJO, LANZADOR_DEL_JAR));
    }

    /**
     * El classpath con cada entrada absoluta, y sin entradas vacías, que la JVM lee como la carpeta de trabajo: el
     * hijo corre en otra carpeta, y una entrada relativa ya no diría lo mismo.
     */
    static String absoluto(String classpath) {
        return Arrays.stream(classpath.split(File.pathSeparator))
                .filter(entrada -> !entrada.isBlank())
                .map(entrada -> Path.of(entrada).toAbsolutePath().toString())
                .collect(Collectors.joining(File.pathSeparator));
    }

    static Optional<Path> jarDeSpringBoot(String texto) {
        String prefijo = "jar:nested:";
        int fin = texto.indexOf("/!");
        if (!texto.startsWith(prefijo) || fin < 0) {
            return Optional.empty();
        }
        try {
            Path jar = Path.of(new URI("file:" + texto.substring(prefijo.length(), fin)));
            return Files.isRegularFile(jar) ? Optional.of(jar) : Optional.empty();
        } catch (URISyntaxException | RuntimeException noEsUnaRuta) {
            return Optional.empty();
        }
    }

    /** Lo que contestó el hijo, ya comprobado. */
    record Respuesta(int resultado, int paginas, boolean cifrado, byte[] copia) {
    }

    /** Por qué no hay respuesta del hijo: solo el código va al registro. */
    static final class Fallo extends Exception {
        final String codigo;

        Fallo(String codigo) {
            super(codigo, null, false, false);
            this.codigo = codigo;
        }
    }

    /** La respuesta del hijo ya entera, como la lee {@link #leerRespuesta(InputStream, boolean, int)}. */
    static Respuesta leerRespuesta(byte[] salida, boolean conCopia, int largoDelPdf) throws Fallo {
        try {
            return leerRespuesta(new ByteArrayInputStream(salida), conCopia, largoDelPdf);
        } catch (IOException noSeLee) {
            throw new Fallo("SALIDA_ROTA");
        }
    }

    /**
     * La respuesta del hijo, leída como una entrada no fiable y a medida que llega: la cabecera exacta, un resultado
     * conocido, de 1 a 31 páginas si abre, ninguna marca desconocida y una copia solo si se pidió y el documento estaba
     * cifrado, de hasta {@link #maximoDeCopia(int)}. La copia se lee en un arreglo de su largo exacto, que se reserva
     * solo después de comprobarlo, y detrás no puede venir nada.
     */
    static Respuesta leerRespuesta(InputStream salida, boolean conCopia, int largoDelPdf) throws Fallo, IOException {
        byte[] cabecera = salida.readNBytes(CertificateInspectionChild.CABECERA);
        if (cabecera.length < CertificateInspectionChild.CABECERA) {
            throw new Fallo("SALIDA_ROTA");
        }
        DataInputStream datos = new DataInputStream(new ByteArrayInputStream(cabecera));
        byte[] magia = datos.readNBytes(CertificateInspectionChild.MAGIA.length);
        int resultado = datos.readUnsignedByte();
        int paginas = datos.readInt();
        int marcas = datos.readUnsignedByte();
        int largo = datos.readInt();
        boolean cifrado = marcas == CertificateInspectionChild.CIFRADO;

        boolean resultadoConocido = resultado >= CertificateInspectionChild.ABRE
                && resultado <= CertificateInspectionChild.SIN_PAGINAS;
        boolean paginasValidas = resultado == CertificateInspectionChild.ABRE
                ? paginas >= 1 && paginas <= CertificateInspectionChild.MAXIMO_PAGINAS_CONTADAS
                : paginas == 0;
        boolean copiaEsperada = conCopia && cifrado && resultado == CertificateInspectionChild.ABRE;
        if (!Arrays.equals(magia, CertificateInspectionChild.MAGIA) || !resultadoConocido || !paginasValidas
                || (marcas & ~CertificateInspectionChild.CIFRADO) != 0 || (copiaEsperada ? largo <= 0 : largo != 0)) {
            throw new Fallo("SALIDA_ROTA");
        }
        if (largo > maximoDeCopia(largoDelPdf)) {
            throw new Fallo("COPIA_DEMASIADO_GRANDE");
        }

        byte[] copia = new byte[largo];
        if (salida.readNBytes(copia, 0, largo) < largo) {
            throw new Fallo("SALIDA_ROTA");
        }
        if (salida.read() != -1) {
            throw new Fallo("SALIDA_DEMASIADO_GRANDE");
        }
        return new Respuesta(resultado, paginas, cifrado, copia);
    }

    /**
     * Lee la respuesta del hijo mientras llega; si no es lo que tiene que ser —también si sigue escribiendo pasada la
     * copia— lo mata en ese momento, sin esperar a su tiempo máximo.
     */
    private static final class Lectura implements Runnable {
        private final Process hijo;
        private final boolean conCopia;
        private final int largoDelPdf;
        private volatile Respuesta respuesta;
        private volatile String fallo;

        Lectura(Process hijo, boolean conCopia, int largoDelPdf) {
            this.hijo = hijo;
            this.conCopia = conCopia;
            this.largoDelPdf = largoDelPdf;
        }

        @Override
        public void run() {
            try (InputStream salida = hijo.getInputStream()) {
                respuesta = leerRespuesta(salida, conCopia, largoDelPdf);
            } catch (Fallo rota) {
                fallo = rota.codigo;
                hijo.destroyForcibly();
            } catch (IOException cortada) {
                fallo = "SALIDA_ROTA";
                hijo.destroyForcibly();
            }
        }
    }
}
