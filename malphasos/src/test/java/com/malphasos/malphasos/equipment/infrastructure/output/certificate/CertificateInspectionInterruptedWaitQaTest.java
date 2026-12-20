package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quien espera turno para revisar un PDF y es interrumpido no recibe un veredicto sobre el archivo (QA, 503
 * ERR_EQUIPMENT_040): la espera acabada por una interrupción es «ahora no», con cuándo volver, como la espera acabada
 * por tiempo, y el hilo sigue marcado como interrumpido. Con esa rama devolviendo un 031, las pruebas del constructor
 * seguían en verde.
 */
class CertificateInspectionInterruptedWaitQaTest {

    @Test
    @DisplayName("la espera de turno interrumpida responde «ahora no» y deja el hilo interrumpido")
    void esperaInterrumpida() throws Exception {
        IsolatedCertificateInspector dormido = HijosFalsos.inspector(HijosFalsos.QueDuerme.class,
                Duration.ofSeconds(3), Duration.ofSeconds(30), 4);
        ExecutorService hilos = Executors.newSingleThreadExecutor();
        try {
            Future<?> primero = hilos.submit(() -> {
                try {
                    dormido.countPages(PdfDePrueba.conPaginas(1, "primero"));
                } catch (RuntimeException alAcabarSuTiempo) {
                    // El hijo que duerme se corta a los tres segundos: no es lo que se prueba.
                }
            });
            Thread.sleep(300);
            AtomicReference<Throwable> visto = new AtomicReference<>();
            AtomicBoolean siguioInterrumpido = new AtomicBoolean();
            Thread segundo = new Thread(() -> {
                try {
                    dormido.countPages(PdfDePrueba.conPaginas(1, "segundo"));
                } catch (Throwable lanzado) {
                    visto.set(lanzado);
                    siguioInterrumpido.set(Thread.currentThread().isInterrupted());
                }
            });
            segundo.start();
            Thread.sleep(300);

            segundo.interrupt();
            segundo.join(5_000);

            assertThat(visto.get()).isInstanceOfSatisfying(CertificateInspectionUnavailableException.class,
                    ahoraNo -> assertThat(ahoraNo.segundosParaReintentar()).isEqualTo(3));
            assertThat(siguioInterrumpido).isTrue();
            primero.get(30, TimeUnit.SECONDS);
        } finally {
            hilos.shutdownNow();
        }
    }
}
