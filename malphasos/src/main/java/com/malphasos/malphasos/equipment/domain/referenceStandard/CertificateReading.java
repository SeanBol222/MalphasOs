package com.malphasos.malphasos.equipment.domain.referenceStandard;

import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Una subida del PDF del certificado de un patrón (V77, 2026-12-19): el registro de lo que la IA propuso, si lo leyó,
 * y de lo que una persona confirmó. No es un agregado con eventos: es la constancia de una operación, y su única
 * regla es que <b>se confirma una vez</b>.
 *
 * <p>Una lectura que va a la IA nace {@link CertificateReadingState#SUBIDA} con el modelo puesto —así cuenta para el
 * tope por hora mientras se lee— y pasa a {@link CertificateReadingState#PROPUESTA} o
 * {@link CertificateReadingState#FALLIDA} con lo que respondió.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public final class CertificateReading {

    public static final int LARGO_MODELO = 80;

    @EqualsAndHashCode.Include
    private final UUID id;

    private final UUID idPatron;

    private final String huella;

    private CertificateReadingState estado;

    /** Solo en FALLIDA. */
    private CertificateReadingFailure motivo;

    /** El modelo de IA que leyó; nulo si no se le pidió leer. */
    private final String modelo;

    /** Solo en PROPUESTA, y se conserva al confirmar. */
    private CertificateProposal propuesta;

    private ConfirmedCertificate confirmado;

    private Integer tokensEntrada;

    private Integer tokensSalida;

    private final Instant fechaLectura;

    private final UUID idOperador;

    private Instant fechaConfirmado;

    private UUID idOperadorConfirmo;

    @SuppressWarnings("java:S107")
    private CertificateReading(
            UUID id, UUID idPatron, String huella, CertificateReadingState estado, CertificateReadingFailure motivo,
            String modelo, CertificateProposal propuesta, ConfirmedCertificate confirmado, Integer tokensEntrada,
            Integer tokensSalida, Instant fechaLectura, UUID idOperador, Instant fechaConfirmado,
            UUID idOperadorConfirmo) {
        this.id = Objects.requireNonNull(id);
        this.idPatron = Objects.requireNonNull(idPatron);
        this.huella = CertificateFile.requireHuella(huella);
        this.estado = Objects.requireNonNull(estado);
        this.motivo = motivo;
        this.modelo = modelo;
        this.propuesta = propuesta;
        this.confirmado = confirmado;
        this.tokensEntrada = tokensEntrada;
        this.tokensSalida = tokensSalida;
        this.fechaLectura = Objects.requireNonNull(fechaLectura);
        this.idOperador = idOperador;
        this.fechaConfirmado = fechaConfirmado;
        this.idOperadorConfirmo = idOperadorConfirmo;
    }

    /** El PDF se subió sin pedir que se leyera (R1). */
    public static CertificateReading uploaded(UUID idPatron, String huella, Instant ahora, UUID idOperador) {
        return new CertificateReading(UUID.randomUUID(), idPatron, huella, CertificateReadingState.SUBIDA, null, null,
                null, null, null, null, ahora, idOperador, null, null);
    }

    /**
     * El PDF se va a leer con ese modelo: nace subida, con el modelo puesto, para que cuente en el tope por hora antes
     * de que la IA responda.
     */
    public static CertificateReading reading(
            UUID idPatron, String huella, String modelo, Instant ahora, UUID idOperador) {
        if (modelo == null || modelo.isBlank() || modelo.length() > LARGO_MODELO) {
            throw new IllegalArgumentException("Una lectura con IA dice con qué modelo, en hasta 80 caracteres");
        }

        return new CertificateReading(UUID.randomUUID(), idPatron, huella, CertificateReadingState.SUBIDA, null,
                modelo, null, null, null, null, ahora, idOperador, null, null);
    }

    /** Leer de la base. */
    @SuppressWarnings("java:S107")
    public static CertificateReading rehydrate(
            UUID id, UUID idPatron, String huella, CertificateReadingState estado, CertificateReadingFailure motivo,
            String modelo, CertificateProposal propuesta, ConfirmedCertificate confirmado, Integer tokensEntrada,
            Integer tokensSalida, Instant fechaLectura, UUID idOperador, Instant fechaConfirmado,
            UUID idOperadorConfirmo) {
        return new CertificateReading(id, idPatron, huella, estado, motivo, modelo, propuesta, confirmado,
                tokensEntrada, tokensSalida, fechaLectura, idOperador, fechaConfirmado, idOperadorConfirmo);
    }

    /** La IA leyó y esto es lo que el servidor propone. */
    public void propose(CertificateProposal nueva, Integer entrada, Integer salida) {
        exigirEnLectura();
        this.estado = CertificateReadingState.PROPUESTA;
        this.propuesta = Objects.requireNonNull(nueva);
        tokens(entrada, salida);
    }

    /** La IA no pudo. Los tokens, si los hubo, se anotan igual: costaron. */
    public void fail(CertificateReadingFailure porQue, Integer entrada, Integer salida) {
        exigirEnLectura();
        this.estado = CertificateReadingState.FALLIDA;
        this.motivo = Objects.requireNonNull(porQue);
        tokens(entrada, salida);
    }

    /**
     * Si al confirmar hay que decir que se comparó la serie (R8): solo cuando la IA leyó y la serie no coincide, o no
     * la encontró. Una lectura subida o fallida no tiene serie leída.
     */
    public boolean exigeConfirmarSerie() {
        return propuesta != null && !propuesta.serie().coincide();
    }

    /** Se confirma una vez (R7). */
    public void confirm(ConfirmedCertificate datos, UUID quien, Instant cuando) {
        if (estado == CertificateReadingState.CONFIRMADA) {
            throw new CertificateReadingAlreadyConfirmedException(id);
        }

        this.estado = CertificateReadingState.CONFIRMADA;
        this.confirmado = Objects.requireNonNull(datos);
        this.idOperadorConfirmo = quien;
        this.fechaConfirmado = Objects.requireNonNull(cuando);
    }

    private void exigirEnLectura() {
        if (estado != CertificateReadingState.SUBIDA || modelo == null) {
            throw new IllegalStateException("Solo una lectura en curso recibe lo que respondió la IA");
        }
    }

    /** Los dos o ninguno, y no negativos: como los guarda la base. */
    private void tokens(Integer entrada, Integer salida) {
        if (entrada == null || salida == null || entrada < 0 || salida < 0) {
            this.tokensEntrada = null;
            this.tokensSalida = null;
            return;
        }

        this.tokensEntrada = entrada;
        this.tokensSalida = salida;
    }
}
