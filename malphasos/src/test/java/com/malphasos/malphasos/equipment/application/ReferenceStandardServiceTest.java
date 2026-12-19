package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.ReferenceStandardService;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.SaveReferenceStandardCommand;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardInternalCodeTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardSerialTakenException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * El catálogo de equipos patrón: la serie no se repite entre los vigentes (2026-10-14), y el código
 * interno tampoco (2026-10-17).
 */
@ExtendWith(MockitoExtension.class)
class ReferenceStandardServiceTest {

    private static final LocalDate VENCE = LocalDate.of(2027, 3, 31);
    private static final ReferenceStandardSheet SIN_FICHA = ReferenceStandardSheet.VACIA;

    @Mock private ReferenceStandardPersistencePort persistencia;
    @Mock private EventDispatcherPort eventos;
    // V77: el certificado que sale al cambiar el número pasa a los anteriores, con la hora de la aplicación.
    @Mock private PreviousCertificatePort anteriores;
    @Spy private Clock reloj = Clock.fixed(Instant.parse("2026-12-19T15:00:00Z"), ZoneId.of("America/Bogota"));

    @InjectMocks private ReferenceStandardService servicio;

    private static ReferenceStandard vigente(String serie) {
        return ReferenceStandard.rehydrate(
                UUID.randomUUID(), "Termómetro patrón", null, serie, "C", VENCE, SIN_FICHA, true, List.of());
    }

    @Test
    @DisplayName("con la serie libre se registra")
    void alta() {
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.empty());
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        ReferenceStandardSheet ficha = new ReferenceStandardSheet("MS-200", null, null, null, null, null);
        ReferenceStandard creado = servicio.create(
                new SaveReferenceStandardCommand(null, "Pesas", null, "SN-1", "C", VENCE, ficha));

        assertThat(creado.getSerie()).isEqualTo("SN-1");
        assertThat(creado.getFicha()).isEqualTo(ficha);
        verify(eventos).dispatchAll(any());
    }

    @Test
    @DisplayName("con la serie de otro vigente no se registra, y dice de cuál")
    void serieOcupada() {
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(vigente("SN-1")));

        assertThatThrownBy(() -> servicio.create(new SaveReferenceStandardCommand(
                        null, "Pesas", null, "SN-1", "C", VENCE, SIN_FICHA)))
                .isInstanceOf(ReferenceStandardSerialTakenException.class)
                .hasMessageContaining("Termómetro patrón");
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("corregir uno sin cambiarle la serie no choca consigo mismo")
    void corregirSinCambiarSerie() {
        ReferenceStandard existente = vigente("SN-1");
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        // Se renueva como se renueva de verdad: certificado, vencimiento y fecha de calibración a la vez.
        ReferenceStandardSheet ficha = new ReferenceStandardSheet(null, null, null, null, VENCE, "Metrología Andina");
        ReferenceStandard renovado = servicio.update(new SaveReferenceStandardCommand(
                existente.getId(), "Termómetro patrón", null, "SN-1", "C-2", VENCE.plusYears(1), ficha));

        assertThat(renovado.getCertificado()).isEqualTo("C-2");
        assertThat(renovado.getFicha()).isEqualTo(ficha);
    }

    @Test
    @DisplayName("uno que no existe responde que no existe")
    void inexistente() {
        UUID id = UUID.randomUUID();
        when(persistencia.findByIdForUpdate(id)).thenReturn(Optional.empty());
        // Si no se comprobara la existencia, el choque de serie sería lo que fallara: se deja abierto.
        lenient().when(persistencia.findActiveBySerie(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.update(
                        new SaveReferenceStandardCommand(id, "N", null, "S", "C", VENCE, SIN_FICHA)))
                .isInstanceOf(ReferenceStandardNotFoundException.class);
    }

    private static ReferenceStandardSheet conCodigo(String codigo) {
        return new ReferenceStandardSheet(null, codigo, null, null, null, null);
    }

    @Test
    @DisplayName("con el código interno de otro vigente no se registra, y dice de cuál")
    void codigoOcupado() {
        ReferenceStandard otro = ReferenceStandard.rehydrate(
                UUID.randomUUID(), "Termómetro patrón", null, "SN-9", "C", VENCE, conCodigo("PT-01"), true, List.of());
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.empty());
        when(persistencia.findActiveByCodigoInterno("PT-01")).thenReturn(Optional.of(otro));

        assertThatThrownBy(() -> servicio.create(new SaveReferenceStandardCommand(
                        null, "Pesas", null, "SN-1", "C", VENCE, conCodigo("PT-01"))))
                .isInstanceOf(ReferenceStandardInternalCodeTakenException.class)
                .hasMessageContaining("PT-01")
                .hasMessageContaining("Termómetro patrón");
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("corregir uno sin cambiarle el código interno no choca consigo mismo")
    void corregirSinCambiarCodigo() {
        ReferenceStandard existente = ReferenceStandard.rehydrate(
                UUID.randomUUID(), "Termómetro patrón", null, "SN-1", "C", VENCE, conCodigo("PT-01"), true, List.of());
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.findActiveByCodigoInterno("PT-01")).thenReturn(Optional.of(existente));
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        ReferenceStandard corregido = servicio.update(new SaveReferenceStandardCommand(
                existente.getId(), "Termómetro patrón", null, "SN-1", "C-2", VENCE, conCodigo("PT-01")));

        assertThat(corregido.getCertificado()).isEqualTo("C-2");
    }

    @Test
    @DisplayName("corregir uno poniéndole el código interno de otro vigente tampoco")
    void corregirAlCodigoDeOtro() {
        ReferenceStandard existente = vigente("SN-1");
        ReferenceStandard otro = ReferenceStandard.rehydrate(
                UUID.randomUUID(), "Barómetro patrón", null, "SN-9", "C", VENCE, conCodigo("PT-01"), true, List.of());
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.findActiveByCodigoInterno("PT-01")).thenReturn(Optional.of(otro));

        assertThatThrownBy(() -> servicio.update(new SaveReferenceStandardCommand(
                        existente.getId(), "Termómetro patrón", null, "SN-1", "C", VENCE, conCodigo("PT-01"))))
                .isInstanceOf(ReferenceStandardInternalCodeTakenException.class)
                .hasMessageContaining("Barómetro patrón");
        verify(persistencia, never()).save(any());
    }

    @Test
    @DisplayName("sin código interno no lo busca: el código es opcional, y muchos patrones no tienen")
    void sinCodigo() {
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.empty());
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        servicio.create(new SaveReferenceStandardCommand(null, "Pesas", null, "SN-1", "C", VENCE, SIN_FICHA));

        verify(persistencia, never()).findActiveByCodigoInterno(any());
    }

    @Test
    @DisplayName("si cambia el número del certificado, el que sale pasa a los anteriores con su PDF (V77)")
    void archivaElCertificadoQueSale() {
        ReferenceStandardSheet ficha = new ReferenceStandardSheet(null, null, null, null, LocalDate.of(2026, 3, 1),
                "Laboratorio de ejemplo");
        ReferenceStandard existente = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termómetro patrón", null,
                "SN-1", "C-1", VENCE, ficha, true, List.of(), "a".repeat(64));
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        ReferenceStandard renovado = servicio.update(new SaveReferenceStandardCommand(
                existente.getId(), "Termómetro patrón", null, "SN-1", "C-2", VENCE.plusYears(1), ficha));

        ArgumentCaptor<PreviousCertificate> anterior = ArgumentCaptor.forClass(PreviousCertificate.class);
        verify(anteriores).save(anterior.capture());
        assertThat(anterior.getValue().idPatron()).isEqualTo(existente.getId());
        assertThat(anterior.getValue().certificado()).isEqualTo("C-1");
        assertThat(anterior.getValue().empresaCalibradora()).isEqualTo("Laboratorio de ejemplo");
        assertThat(anterior.getValue().fechaCalibracion()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(anterior.getValue().vencimiento()).isEqualTo(VENCE);
        assertThat(anterior.getValue().huellaCertificado()).isEqualTo("a".repeat(64));
        assertThat(anterior.getValue().reemplazado()).isEqualTo(Instant.parse("2026-12-19T15:00:00Z"));
        assertThat(renovado.getHuellaCertificado()).isNull();
    }

    @Test
    @DisplayName("al renovar a mano, los eventos salen después de guardar el anterior (V77)")
    void eventosDespuesDelAnterior() {
        ReferenceStandard existente = vigente("SN-1");
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        servicio.update(new SaveReferenceStandardCommand(
                existente.getId(), "Termómetro patrón", null, "SN-1", "C-2", VENCE, SIN_FICHA));

        org.mockito.InOrder orden = org.mockito.Mockito.inOrder(persistencia, anteriores, eventos);
        orden.verify(persistencia).save(any());
        orden.verify(anteriores).save(any());
        orden.verify(eventos).dispatchAll(any());
    }

    @Test
    @DisplayName("si no cambia el número, no pasa nada a los anteriores y el PDF se conserva (V77)")
    void sinCambioDeNumeroNoArchiva() {
        ReferenceStandard existente = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termómetro patrón", null,
                "SN-1", "C-1", VENCE, SIN_FICHA, true, List.of(), "a".repeat(64));
        when(persistencia.findByIdForUpdate(existente.getId())).thenReturn(Optional.of(existente));
        when(persistencia.findActiveBySerie("SN-1")).thenReturn(Optional.of(existente));
        when(persistencia.save(any())).thenAnswer(i -> i.getArgument(0));

        ReferenceStandard corregido = servicio.update(new SaveReferenceStandardCommand(
                existente.getId(), "Termómetro de referencia", null, "SN-1", " C-1 ", VENCE.plusYears(1), SIN_FICHA));

        verify(anteriores, never()).save(any());
        assertThat(corregido.getHuellaCertificado()).isEqualTo("a".repeat(64));
    }
}
