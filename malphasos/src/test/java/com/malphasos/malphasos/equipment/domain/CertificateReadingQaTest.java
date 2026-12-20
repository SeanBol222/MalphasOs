package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Las reglas propias del registro de una lectura (V77) que la batería no cuidaba sola (QA, segunda ronda completa,
 * 2026-12-20): con qué modelo se lee, qué estado recibe lo que respondió la IA, que se confirma una vez y cómo se
 * guardan los tokens.
 */
class CertificateReadingQaTest {

    private static final UUID PATRON = UUID.randomUUID();
    private static final String HUELLA = "b".repeat(64);
    private static final Instant AHORA = Instant.parse("2026-12-19T15:00:00Z");

    private static CertificateProposal propuesta() {
        return new CertificateProposal(new CertificateProposal.Serial("TH-1", 1, true),
                new CertificateProposal.Read<>("LE-1", 1, false), new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(null, null, false), new CertificateProposal.Read<>(null, null, false),
                new CertificateProposal.Read<>(null, null, false), List.of());
    }

    private static ConfirmedCertificate confirmado(UUID idLectura) {
        return new ConfirmedCertificate(idLectura, "LE-1", null, null, LocalDate.of(2027, 1, 1), null, null,
                List.of(), false);
    }

    @Test
    @DisplayName("una lectura con IA dice con qué modelo: en blanco o de más de 80 caracteres no")
    void elModelo() {
        assertThatThrownBy(() -> CertificateReading.reading(PATRON, HUELLA, "   ", AHORA, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CertificateReading.reading(PATRON, HUELLA, "m".repeat(81), AHORA, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(CertificateReading.reading(PATRON, HUELLA, "m".repeat(80), AHORA, null).getModelo())
                .hasSize(80);
    }

    @Test
    @DisplayName("lo que respondió la IA solo lo recibe una lectura en curso: no una subida sin leer")
    void soloEnCurso() {
        CertificateReading subida = CertificateReading.uploaded(PATRON, HUELLA, AHORA, null);

        assertThatThrownBy(() -> subida.propose(propuesta(), 1, 1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> subida.fail(CertificateReadingFailure.RESPUESTA_INVALIDA, 1, 1))
                .isInstanceOf(IllegalStateException.class);
        assertThat(subida.getEstado()).isEqualTo(CertificateReadingState.SUBIDA);
    }

    @Test
    @DisplayName("una lectura que ya recibió su respuesta no recibe otra")
    void unaSolaRespuesta() {
        CertificateReading lectura = CertificateReading.reading(PATRON, HUELLA, "modelo", AHORA, null);
        lectura.propose(propuesta(), 10, 20);

        assertThatThrownBy(() -> lectura.fail(CertificateReadingFailure.SERVICIO_NO_RESPONDE, 1, 1))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> lectura.propose(propuesta(), 1, 1)).isInstanceOf(IllegalStateException.class);
        assertThat(lectura.getEstado()).isEqualTo(CertificateReadingState.PROPUESTA);
        assertThat(lectura.getTokensEntrada()).isEqualTo(10);
    }

    @Test
    @DisplayName("se confirma una vez")
    void unaVez() {
        CertificateReading lectura = CertificateReading.uploaded(PATRON, HUELLA, AHORA, null);
        lectura.confirm(confirmado(lectura.getId()), null, AHORA);

        assertThatThrownBy(() -> lectura.confirm(confirmado(lectura.getId()), null, AHORA))
                .isInstanceOf(CertificateReadingAlreadyConfirmedException.class);
    }

    @Test
    @DisplayName("tokens negativos, o uno sin el otro, se guardan nulos los dos")
    void tokens() {
        CertificateReading negativos = CertificateReading.reading(PATRON, HUELLA, "modelo", AHORA, null);
        negativos.propose(propuesta(), -1, 5);
        CertificateReading uno = CertificateReading.reading(PATRON, HUELLA, "modelo", AHORA, null);
        uno.fail(CertificateReadingFailure.RESPUESTA_INVALIDA, 7, null);
        CertificateReading salidaNegativa = CertificateReading.reading(PATRON, HUELLA, "modelo", AHORA, null);
        salidaNegativa.fail(CertificateReadingFailure.RESPUESTA_INVALIDA, 7, -3);

        assertThat(negativos.getTokensEntrada()).isNull();
        assertThat(negativos.getTokensSalida()).isNull();
        assertThat(uno.getTokensEntrada()).isNull();
        assertThat(uno.getTokensSalida()).isNull();
        assertThat(salidaNegativa.getTokensEntrada()).isNull();
        assertThat(salidaNegativa.getTokensSalida()).isNull();
    }
}
