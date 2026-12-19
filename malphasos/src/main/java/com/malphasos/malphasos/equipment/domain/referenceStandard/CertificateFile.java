package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * El PDF de un certificado de calibración (V77, 2026-12-19), sin sus bytes: lo que se dice de él. Se guarda una vez
 * por la huella SHA-256 de sus bytes, de modo que el mismo PDF subido dos veces es un solo archivo.
 *
 * @param idOperador quien tenía la sesión al subirlo; nulo si fue un SuperUsuario sin ficha
 */
public record CertificateFile(
        String huella, String nombre, int paginas, int tamanoBytes, Instant subido, UUID idOperador) {

    /** 20 MB: lo que admite el esquema y lo que la pantalla comprueba antes de enviar. */
    public static final int MAXIMO_BYTES = 20 * 1024 * 1024;

    public static final int MAXIMO_PAGINAS = 30;

    public static final int LARGO_NOMBRE = 200;

    /** El nombre que lleva un archivo que llegó sin nombre o con uno que no deja nada al sanearlo. */
    public static final String NOMBRE_POR_DEFECTO = "certificado.pdf";

    private static final Pattern HUELLA = Pattern.compile("^[0-9a-f]{64}$");

    public CertificateFile {
        requireHuella(huella);
        Objects.requireNonNull(subido, "Un archivo dice cuándo se subió");
        if (nombre == null || nombre.isBlank() || nombre.codePointCount(0, nombre.length()) > LARGO_NOMBRE) {
            throw new IllegalArgumentException("El nombre de un archivo tiene de 1 a " + LARGO_NOMBRE + " caracteres");
        }
        if (paginas < 1 || paginas > MAXIMO_PAGINAS) {
            throw new IllegalArgumentException("Un certificado tiene de 1 a " + MAXIMO_PAGINAS + " páginas");
        }
        if (tamanoBytes < 1 || tamanoBytes > MAXIMO_BYTES) {
            throw new IllegalArgumentException("Un certificado pesa como mucho 20 MB");
        }
    }

    /** La huella de esos bytes: SHA-256 en hexadecimal y minúsculas, como la de {@code imagen_documento}. */
    public static String huellaDe(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException imposible) {
            throw new IllegalStateException("La JVM no trae SHA-256", imposible);
        }
    }

    /** Si tiene la forma de una huella: 64 cifras hexadecimales en minúsculas. */
    public static boolean esHuella(String valor) {
        return valor != null && HUELLA.matcher(valor).matches();
    }

    /** La misma huella si tiene su forma; si no, un dato inválido. */
    public static String requireHuella(String valor) {
        if (!esHuella(valor)) {
            throw new IllegalArgumentException("La huella de un archivo son 64 cifras hexadecimales en minúsculas");
        }

        return valor;
    }

    /**
     * El nombre con que se subió, saneado (R3): sin la ruta que algunos navegadores mandan, sin caracteres de control
     * ni de formato, sin comillas ni barras, y recortado a {@value #LARGO_NOMBRE}. Nunca se usa como ruta: solo se
     * muestra y se pone en la cabecera de la descarga.
     */
    public static String sanitizeName(String original) {
        if (original == null) {
            return NOMBRE_POR_DEFECTO;
        }

        String sinRuta = original;
        int corte = Math.max(sinRuta.lastIndexOf('/'), sinRuta.lastIndexOf('\\'));
        if (corte >= 0) {
            sinRuta = sinRuta.substring(corte + 1);
        }

        StringBuilder limpio = new StringBuilder();
        sinRuta.codePoints()
                .filter(c -> !Character.isISOControl(c))
                .filter(c -> switch (Character.getType(c)) {
                    case Character.FORMAT, Character.SURROGATE, Character.LINE_SEPARATOR,
                            Character.PARAGRAPH_SEPARATOR -> false;
                    default -> true;
                })
                .filter(c -> c != '"' && c != '\\' && c != '/')
                .forEach(limpio::appendCodePoint);

        String recortado = limpio.toString().strip();
        while (recortado.startsWith(".")) {
            recortado = recortado.substring(1).strip();
        }
        // La columna cuenta caracteres, no unidades de UTF-16: se corta por puntos de código, sin partir un par.
        if (recortado.codePointCount(0, recortado.length()) > LARGO_NOMBRE) {
            recortado = recortado.substring(0, recortado.offsetByCodePoints(0, LARGO_NOMBRE)).strip();
        }

        return recortado.isEmpty() ? NOMBRE_POR_DEFECTO : recortado;
    }
}
