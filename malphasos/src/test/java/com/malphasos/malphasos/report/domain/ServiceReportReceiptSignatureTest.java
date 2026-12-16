package com.malphasos.malphasos.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReceiptSignature;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportReceiptSignedEvent;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quien recibe el servicio firma el recibido (V39, 2026-10-17): RF-18. Desde el 2026-12-15 solo de un
 * reporte cerrado, porque la firma se da en la ficha de la orden después del cierre.
 */
class ServiceReportReceiptSignatureTest {

    private static final IntakeCheck CONFORME = new IntakeCheck(IntakeState.CONFORME, null);
    private static final Handover ANA = new Handover("Ana Pérez", "52123456", "Jefe de enfermeria");
    private static final String HUELLA = "a".repeat(64);
    private static final LocalDateTime CUANDO = LocalDateTime.of(2026, 10, 17, 9, 30);

    private static ServiceReport borrador() {
        ServiceReport reporte = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
        reporte.recordIntake(CONFORME, CONFORME, List.of());
        reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
        reporte.pullEvents();
        return reporte;
    }

    private static ServiceReport cerrado() {
        ServiceReport reporte = borrador();
        reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
        reporte.pullEvents();
        return reporte;
    }

    /** Un reporte de antes del 2026-12-15, leído de la base con quien recibe escrito y, si se da, firmado. */
    private static ServiceReport deAntes(ReportState estado, Handover recibe, ReceiptSignature firma) {
        return ServiceReport.rehydrate(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), estado, null, null,
                "Limpieza", null, null, null, List.of(), CONFORME, CONFORME, List.of(), recibe,
                ServiceResult.OPERATIVO, estado == ReportState.FINALIZADO ? CUANDO.minusDays(1) : null, List.of(),
                List.of(), true, estado == ReportState.FINALIZADO ? UnDocumento.CUALQUIERA : null, false, firma, null);
    }

    @Test
    @DisplayName("un reporte cerrado se firma: guarda quién firmó, la huella y cuándo, y lo cuenta")
    void firmarUnCerrado() {
        ServiceReport reporte = cerrado();
        LocalDateTime finalizado = reporte.getFinalizado();

        reporte.signReceipt(ANA, HUELLA, CUANDO);

        assertThat(reporte.getRecibe()).isEqualTo(ANA);
        assertThat(reporte.getFirmaRecibe()).isEqualTo(new ReceiptSignature(HUELLA, CUANDO));
        assertThat(reporte.firmadoPorQuienRecibe()).isTrue();
        assertThat(reporte.pullEvents()).singleElement().isInstanceOf(ServiceReportReceiptSignedEvent.class);
        // Es lo único que se le añade: lo demás no cambia.
        assertThat(reporte.getFinalizado()).isEqualTo(finalizado);
        assertThat(reporte.getDocumento()).isEqualTo(UnDocumento.CUALQUIERA);
    }

    @Test
    @DisplayName("un borrador no se firma: 409, sin firma, sin nombre y sin evento")
    void unBorradorNoSeFirma() {
        ServiceReport reporte = borrador();

        assertThatIllegalStateException().isThrownBy(() -> reporte.signReceipt(ANA, HUELLA, CUANDO))
                .withMessage("Solo se firma el recibido de un reporte cerrado");

        assertThat(reporte.getFirmaRecibe()).isNull();
        assertThat(reporte.getRecibe()).isNull();
        assertThat(reporte.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("un borrador tampoco lo firma una persona registrada: la misma guarda")
    void unBorradorNoLoFirmaUnaPersona() {
        ServiceReport reporte = borrador();

        assertThatIllegalStateException()
                .isThrownBy(() -> reporte.signReceiptAs(UUID.randomUUID(), HUELLA, CUANDO))
                .withMessage("Solo se firma el recibido de un reporte cerrado");

        assertThat(reporte.getIdRecibe()).isNull();
        assertThat(reporte.getFirmaRecibe()).isNull();
        assertThat(reporte.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("quien firma sustituye a quien se había escrito como receptor en un borrador de antes")
    void firmaOtraPersona() {
        ServiceReport reporte = deAntes(ReportState.FINALIZADO, new Handover("Luis Gómez", null, null), null);

        reporte.signReceipt(ANA, HUELLA, CUANDO);

        assertThat(reporte.getRecibe()).isEqualTo(ANA);
    }

    @Test
    @DisplayName("un borrador de antes que ya estaba firmado conserva su firma, también al cerrarse")
    void borradorViejoFirmado() {
        ReceiptSignature firma = new ReceiptSignature(HUELLA, CUANDO);
        ServiceReport reporte = deAntes(ReportState.BORRADOR, ANA, firma);

        reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());

        assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        assertThat(reporte.getFirmaRecibe()).isEqualTo(firma);
        assertThat(reporte.getRecibe()).isEqualTo(ANA);
        assertThat(reporte.firmadoPorQuienRecibe()).isTrue();
        assertThatIllegalStateException()
                .isThrownBy(() -> reporte.signReceipt(new Handover("Otra", null, null), "b".repeat(64), CUANDO))
                .withMessageContaining("ya tiene la firma");
    }

    @Test
    @DisplayName("firmado no se vuelve a firmar, ni con la misma firma")
    void unaSolaVez() {
        ServiceReport reporte = cerrado();
        reporte.signReceipt(ANA, HUELLA, CUANDO);
        reporte.pullEvents();

        assertThatIllegalStateException()
                .isThrownBy(() -> reporte.signReceipt(new Handover("Otra", null, null), "b".repeat(64), CUANDO))
                .withMessageContaining("ya tiene la firma");
        assertThat(reporte.getRecibe()).isEqualTo(ANA);
        assertThat(reporte.getFirmaRecibe().huella()).isEqualTo(HUELLA);
        assertThat(reporte.pullEvents()).isEmpty();
    }

    @Test
    @DisplayName("un reporte retirado no se firma")
    void retirado() {
        ServiceReport reporte = cerrado();
        reporte.deactivate();

        assertThatIllegalStateException().isThrownBy(() -> reporte.signReceipt(ANA, HUELLA, CUANDO))
                .withMessageContaining("retirado");
        assertThat(reporte.getFirmaRecibe()).isNull();
    }

    @Test
    @DisplayName("sin quién firma, sin huella o sin cuándo, no hay firma")
    void loQueLaFirmaExige() {
        assertThatNullPointerException().isThrownBy(() -> cerrado().signReceipt(null, HUELLA, CUANDO));
        assertThatNullPointerException().isThrownBy(() -> cerrado().signReceipt(ANA, null, CUANDO));
        assertThatNullPointerException().isThrownBy(() -> cerrado().signReceipt(ANA, HUELLA, null));
    }

    // --- Quien recibe como persona registrada (V55, 2026-11-01) ----------------------------------

    @Test
    @DisplayName("una persona registrada firma: queda su identificador y no se copia ningún nombre")
    void firmaUnaPersonaRegistrada() {
        ServiceReport reporte = deAntes(ReportState.FINALIZADO, new Handover("Luis Gómez", null, null), null);
        UUID supervisor = UUID.randomUUID();

        reporte.signReceiptAs(supervisor, HUELLA, CUANDO);

        assertThat(reporte.getIdRecibe()).isEqualTo(supervisor);
        // Lo anotado sin firmar se descarta: quien firma es ella, y su nombre sale de su ficha.
        assertThat(reporte.getRecibe()).isNull();
        assertThat(reporte.getFirmaRecibe()).isEqualTo(new ReceiptSignature(HUELLA, CUANDO));
        assertThat(reporte.pullEvents()).singleElement().isInstanceOf(ServiceReportReceiptSignedEvent.class);
    }

    @Test
    @DisplayName("firmado, una persona registrada no vuelve a firmar, ni un retirado se firma")
    void personaRegistradaUnaSolaVez() {
        ServiceReport reporte = cerrado();
        reporte.signReceipt(ANA, HUELLA, CUANDO);

        assertThatIllegalStateException()
                .isThrownBy(() -> reporte.signReceiptAs(UUID.randomUUID(), HUELLA, CUANDO))
                .withMessageContaining("ya tiene la firma");
        assertThat(reporte.getIdRecibe()).isNull();
        assertThat(reporte.getRecibe()).isEqualTo(ANA);

        ServiceReport retirado = cerrado();
        retirado.deactivate();
        assertThatIllegalStateException()
                .isThrownBy(() -> retirado.signReceiptAs(UUID.randomUUID(), HUELLA, CUANDO))
                .withMessageContaining("retirado");
    }
}
