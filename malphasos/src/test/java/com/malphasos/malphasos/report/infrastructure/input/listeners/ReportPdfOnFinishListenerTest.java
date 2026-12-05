package com.malphasos.malphasos.report.infrastructure.input.listeners;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfUnavailableException;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportFinishedEvent;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Al cerrar un informe, su PDF se guarda en segundo plano (2026-12-05). */
class ReportPdfOnFinishListenerTest {

    private static final UUID INFORME = UUID.fromString("1dc6f5c8-0000-4000-8000-000000000001");

    private final ServiceReportServicePort reportes = mock(ServiceReportServicePort.class);

    private static ServiceReportFinishedEvent cerrado() {
        return new ServiceReportFinishedEvent(
                EventMetadata.of("ServiceReport", ServiceReportFinishedEvent.TYPE, INFORME.toString()), null);
    }

    @Test
    @DisplayName("pide el PDF del informe cerrado, que es lo que lo convierte y lo guarda, en el ejecutor")
    void pideElPdf() {
        Runnable[] encargado = new Runnable[1];
        ReportPdfOnFinishListener oyente = new ReportPdfOnFinishListener(reportes, tarea -> encargado[0] = tarea);

        oyente.alCerrar(cerrado());

        // Nada en el hilo de quien cerró: va al ejecutor.
        org.mockito.Mockito.verifyNoInteractions(reportes);
        encargado[0].run();
        verify(reportes).pdf(INFORME, ReadScope.unrestricted());
    }

    @Test
    @DisplayName("si Gotenberg no responde, no lanza: el PDF se convertirá al pedirlo")
    void sinGotenberg() {
        when(reportes.pdf(any(), any())).thenThrow(new ReportPdfUnavailableException(new RuntimeException("caído")));
        ReportPdfOnFinishListener oyente = new ReportPdfOnFinishListener(reportes, Runnable::run);

        assertThatCode(() -> oyente.alCerrar(cerrado())).doesNotThrowAnyException();
    }
}
