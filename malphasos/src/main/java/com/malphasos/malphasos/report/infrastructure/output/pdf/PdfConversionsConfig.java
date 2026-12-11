package com.malphasos.malphasos.report.infrastructure.output.pdf;

import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Los hilos que convierten los PDF del ZIP de una orden (2026-12-05): {@code app.pdf.parallel-conversions},
 * uno por defecto.
 *
 * <p>Uno solo para todas las descargas, a propósito: dos ZIP a la vez se reparten los mismos hilos y no le
 * piden a Gotenberg más conversiones simultáneas que estas.
 *
 * <p>Desde el 2026-12-11 el mismo número acota además toda conversión, también las que no pasan por aquí —el
 * PDF suelto de un informe, la hoja de vida—: ver {@code GotenbergPdfConverter}.
 *
 * <p><b>Por qué uno, y no los cuatro que se pensaron.</b> Una conversión ya ocupa unos dos núcleos, y el
 * servidor en línea tiene dos vCPU, compartidas con PostgreSQL, Keycloak y el backend. Medido con 24
 * conversiones del mismo informe y Gotenberg limitado a dos CPU: una a una, 4,4 s; de dos en dos, 5,0, y de
 * cuatro en cuatro, 5,5 —se disputan los núcleos y cada una tarda más del doble—. Con doce núcleos sí
 * ayuda, hasta dos: 4,2 s una a una y 3,0 de dos en dos, y el ZIP de una orden de 33 informes baja de 12,3 s
 * a 8,2; con cuatro u ocho, lo mismo que con dos, porque el Chromium de un Gotenberg no pasa de unos cuatro
 * núcleos. En un servidor con más núcleos se sube a dos con la propiedad, sin tocar código.
 */
@Configuration
public class PdfConversionsConfig {

    @Bean(name = ServiceReportService.CONVERSIONES_DE_PDF, destroyMethod = "shutdown")
    ExecutorService pdfConversions(@Value("${app.pdf.parallel-conversions:1}") int hilos) {
        AtomicInteger numero = new AtomicInteger();

        return Executors.newFixedThreadPool(hilos, tarea -> {
            Thread hilo = new Thread(tarea, "conversion-pdf-" + numero.incrementAndGet());
            hilo.setDaemon(true);

            return hilo;
        });
    }
}
