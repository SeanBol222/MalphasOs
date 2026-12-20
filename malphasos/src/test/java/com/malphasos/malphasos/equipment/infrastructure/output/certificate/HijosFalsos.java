package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Hijos que no son el de verdad, para probar lo que el padre hace cuando el hijo se porta mal: cada uno es un
 * {@code main} que se lanza con el classpath de las pruebas y no mira el PDF.
 */
public final class HijosFalsos {

    private HijosFalsos() {
    }

    /** Un inspector que lanza ese hijo falso, con su tope de memoria y de tiempo. */
    static IsolatedCertificateInspector inspector(Class<?> hijo, Duration tiempo) {
        return inspector(hijo, tiempo, tiempo.multipliedBy(2), IsolatedCertificateInspector.MAXIMO_EN_COLA);
    }

    static IsolatedCertificateInspector inspector(Class<?> hijo, Duration tiempo, Duration espera, int enCola) {
        String java = ProcessHandle.current().info().command().orElseThrow();
        return new IsolatedCertificateInspector(256, tiempo, espera, enCola,
                Optional.of(List.of(java, "-cp", System.getProperty("java.class.path"), hijo.getName())));
    }

    /** Una cola siempre llena: el turno se rechaza en el acto (COLA_LLENA), con el tiempo de un hijo de 2 s. */
    public static CertificatePdfPort colaLlena() {
        return inspector(QueDuerme.class, Duration.ofSeconds(2), Duration.ofSeconds(4), 0);
    }

    /** Un hijo dormido con 2 s de tiempo y 300 ms de espera de turno: quien llega detrás se va (ESPERA). */
    public static CertificatePdfPort dormidoConPocaEspera() {
        return inspector(QueDuerme.class, Duration.ofSeconds(2), Duration.ofMillis(300),
                IsolatedCertificateInspector.MAXIMO_EN_COLA);
    }

    /** Un hijo que no arranca: el ejecutable no existe (NO_ARRANCA). */
    public static CertificatePdfPort sinArrancar() {
        return new IsolatedCertificateInspector(256, Duration.ofSeconds(20),
                Optional.of(List.of("/no/existe/java", "-cp", "x", IsolatedCertificateInspector.HIJO)));
    }

    /** Un hijo que se duerme con el PDF y se mata a su tiempo, 1 s: es el archivo, no el turno. */
    public static CertificatePdfPort dormidoConElArchivo() {
        return inspector(QueDuerme.class, Duration.ofSeconds(1));
    }

    private static DataOutputStream cabecera(int resultado, int paginas, int marcas, int largo) throws IOException {
        DataOutputStream salida = new DataOutputStream(new BufferedOutputStream(System.out, 1 << 16));
        salida.write(CertificateInspectionChild.MAGIA);
        salida.writeByte(resultado);
        salida.writeInt(paginas);
        salida.writeByte(marcas);
        salida.writeInt(largo);
        return salida;
    }

    /** Contesta «abre, cifrado» con una copia de 30 MB, sea cual sea el PDF. */
    static final class ConCopiaGrande {
        public static void main(String[] args) throws IOException {
            int largo = 30 * 1024 * 1024;
            DataOutputStream salida = cabecera(CertificateInspectionChild.ABRE, 1, CertificateInspectionChild.CIFRADO,
                    largo);
            salida.write(new byte[largo]);
            salida.flush();
        }
    }

    /** Contesta «abre, 1 página» y sigue escribiendo para siempre. */
    static final class QueNoCalla {
        public static void main(String[] args) throws IOException {
            DataOutputStream salida = cabecera(CertificateInspectionChild.ABRE, 1, 0, 0);
            byte[] trozo = new byte[64 * 1024];
            while (true) {
                salida.write(trozo);
            }
        }
    }

    /** Se queda dormido sin contestar. */
    static final class QueDuerme {
        public static void main(String[] args) throws InterruptedException {
            Thread.sleep(Long.MAX_VALUE);
        }
    }
}
