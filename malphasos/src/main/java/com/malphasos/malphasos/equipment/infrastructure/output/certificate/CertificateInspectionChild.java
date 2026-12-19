package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/**
 * El proceso aparte que abre el PDF de un certificado con PDFBox (V77): la aplicación nunca abre en su propio proceso
 * un PDF que no generó ella. Lo lanza {@link IsolatedCertificateInspector} con poca memoria y un tiempo máximo; si el
 * PDF es una bomba de descompresión, lo que se acaba es la memoria de este proceso, que muere, y no la de la
 * aplicación.
 *
 * <p>Recibe su tiempo máximo en milisegundos como primer argumento y se detiene solo al pasarlo. Lee un PDF de la
 * entrada estándar, lo abre, cuenta sus páginas recorriéndolas —hasta 31: basta saber que pasa de
 * 30— y, si se le pide con {@code --copia}, escribe una copia sin las restricciones del dueño. Contesta por la salida
 * estándar con un protocolo binario fijo y no dice nada más: la salida y el error estándar se tapan antes de tocar
 * PDFBox, para que ni un registro de la librería, con trozos del contenido, salga del proceso ni se mezcle con la
 * respuesta.
 *
 * <p><b>El protocolo</b>, en big-endian: los cuatro bytes {@code MCI1}; un byte con el resultado ({@link #ABRE},
 * {@link #PIDE_CONTRASENA}, {@link #ROTO} o {@link #SIN_PAGINAS}); un entero con las páginas contadas; un byte de
 * marcas ({@link #CIFRADO} si lleva restricciones del dueño); un entero con el largo de la copia, y la copia. Sin
 * Spring: solo PDFBox y la biblioteca de Java.
 */
public final class CertificateInspectionChild {

    static final byte[] MAGIA = {'M', 'C', 'I', '1'};
    static final int CABECERA = MAGIA.length + 1 + 4 + 1 + 4;

    static final int ABRE = 0;
    static final int PIDE_CONTRASENA = 1;
    static final int ROTO = 2;
    static final int SIN_PAGINAS = 3;

    static final int CIFRADO = 1;

    static final String COPIA = "--copia";

    /** El código con el que el hijo se detiene a sí mismo al pasar su tiempo. */
    static final int SALIDA_POR_TIEMPO = 4;

    /** Una página más que el tope del certificado: basta saber que lo pasa. */
    static final int MAXIMO_PAGINAS_CONTADAS = 31;

    /** Lo más que se lee de la entrada: el tope de la subida es de 20 MB. */
    static final int MAXIMO_ENTRADA = 32 * 1024 * 1024;

    private CertificateInspectionChild() {
    }

    public static void main(String[] args) throws IOException {
        OutputStream respuesta = new FileOutputStream(FileDescriptor.out);
        PrintStream nada = new PrintStream(OutputStream.nullOutputStream());
        System.setOut(nada);
        System.setErr(nada);

        if (args.length < 1 || args.length > 2 || (args.length == 2 && !COPIA.equals(args[1]))) {
            Runtime.getRuntime().halt(2);
        }
        detenerseA(Long.parseLong(args[0]));
        boolean copia = args.length == 2;
        byte[] pdf = leerEntrada(System.in);
        try (OutputStream salida = new BufferedOutputStream(respuesta)) {
            responder(pdf, copia, salida);
        }
    }

    /**
     * Un hilo que detiene el proceso al pasar su tiempo, aunque el padre ya no esté para matarlo: un hijo huérfano no
     * corre para siempre. {@code halt} y no {@code exit}: no espera a nada.
     */
    static void detenerseA(long milisegundos) {
        Thread reloj = new Thread(() -> {
            try {
                Thread.sleep(milisegundos);
            } catch (InterruptedException interrumpido) {
                Thread.currentThread().interrupt();
            }
            Runtime.getRuntime().halt(SALIDA_POR_TIEMPO);
        }, "tiempo-del-hijo");
        reloj.setDaemon(true);
        reloj.start();
    }

    private static byte[] leerEntrada(InputStream entrada) throws IOException {
        byte[] pdf = entrada.readNBytes(MAXIMO_ENTRADA + 1);
        if (pdf.length > MAXIMO_ENTRADA) {
            throw new IOException("entrada demasiado grande");
        }
        return pdf;
    }

    /** Abre el PDF y escribe la respuesta. Un {@link Error} —la memoria que se acaba— no se atrapa: mata el proceso. */
    static void responder(byte[] pdf, boolean conCopia, OutputStream salida) throws IOException {
        int resultado;
        int paginas = 0;
        boolean cifrado = false;
        byte[] copia = new byte[0];
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            for (PDPage ignorada : documento.getPages()) {
                paginas++;
                if (paginas >= MAXIMO_PAGINAS_CONTADAS) {
                    break;
                }
            }
            cifrado = documento.isEncrypted();
            resultado = paginas < 1 ? SIN_PAGINAS : ABRE;
            if (resultado == ABRE && conCopia && cifrado) {
                documento.setAllSecurityToBeRemoved(true);
                ByteArrayOutputStream sinRestricciones = new ByteArrayOutputStream(pdf.length);
                documento.save(sinRestricciones);
                copia = sinRestricciones.toByteArray();
            }
        } catch (InvalidPasswordException conContrasena) {
            resultado = PIDE_CONTRASENA;
            paginas = 0;
        } catch (IOException | RuntimeException roto) {
            resultado = ROTO;
            paginas = 0;
            cifrado = false;
            copia = new byte[0];
        }

        DataOutputStream datos = new DataOutputStream(salida);
        datos.write(MAGIA);
        datos.writeByte(resultado);
        datos.writeInt(paginas);
        datos.writeByte(cifrado ? CIFRADO : 0);
        datos.writeInt(copia.length);
        datos.write(copia);
        datos.flush();
    }
}
