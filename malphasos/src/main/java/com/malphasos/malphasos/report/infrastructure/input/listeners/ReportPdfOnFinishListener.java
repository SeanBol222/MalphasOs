package com.malphasos.malphasos.report.infrastructure.input.listeners;

import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportService;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportFinishedEvent;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.util.UUID;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Al cerrar un informe, su PDF se convierte y se guarda en segundo plano (2026-12-05, decidido por el
 * usuario): la primera descarga ya no espera la conversión. Los informes cerrados antes —el historial
 * cargado— se guardan la primera vez que alguien los pide.
 *
 * <p>Después del commit, porque antes el informe todavía no está cerrado para nadie más, y en el ejecutor
 * de las conversiones del ZIP, para no pedirle a Gotenberg más de lo que ese ejecutor deja. Si falla
 * —Gotenberg caído—, no pasa nada que un aviso no cuente: el PDF se convertirá cuando se pida.
 *
 * <p>Es el primer consumidor de un evento de dominio desde que {@code V52} retiró el de la hoja de vida.
 * Se apaga con {@code app.pdf.generate-on-finish: false}, como en las pruebas, donde no hay Gotenberg.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.pdf.generate-on-finish", havingValue = "true", matchIfMissing = true)
public class ReportPdfOnFinishListener {

    private final ServiceReportServicePort reportes;
    private final Executor conversiones;

    public ReportPdfOnFinishListener(ServiceReportServicePort reportes,
            @Qualifier(ServiceReportService.CONVERSIONES_DE_PDF) Executor conversiones) {
        this.reportes = reportes;
        this.conversiones = conversiones;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alCerrar(ServiceReportFinishedEvent cerrado) {
        UUID id = UUID.fromString(cerrado.metadata().aggregateId());
        conversiones.execute(() -> {
            try {
                reportes.pdf(id, ReadScope.unrestricted());
            } catch (RuntimeException fallo) {
                log.warn("No se pudo guardar el PDF del informe {} al cerrarlo: se convertirá al pedirlo", id, fallo);
            }
        });
    }
}
