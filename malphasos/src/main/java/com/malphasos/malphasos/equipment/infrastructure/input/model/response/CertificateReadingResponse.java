package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Una subida del PDF de un certificado y, si se leyó, lo que se propone (V77). Lo que vino de la IA es un dato: la
 * pantalla lo pinta como texto.
 */
@Schema(name = "CertificateReadingResponse")
public record CertificateReadingResponse(
        @Schema(description = "La lectura; se cita al confirmar") UUID id,
        @Schema(description = "SUBIDA: no se pidio leer. PROPUESTA: la IA leyo. FALLIDA: la IA no pudo",
                allowableValues = {"SUBIDA", "PROPUESTA", "FALLIDA"})
        String estado,
        @Schema(description = "Solo en FALLIDA", types = {"string", "null"},
                allowableValues = {"NO_ES_CERTIFICADO", "SERVICIO_NO_RESPONDE", "RESPUESTA_INVALIDA"})
        String motivo,
        File archivo,
        @Schema(description = "Solo en PROPUESTA", types = {"object", "null"})
        Proposal propuesta) {

    @Schema(name = "CertificateReadingFile")
    public record File(String huella, String nombre, int paginas, int tamanoBytes) {
    }

    @Schema(name = "CertificateReadingSerial")
    public record Serial(@Schema(types = {"string", "null"}) String valor, @Schema(types = {"integer", "null"}) Integer pagina,
                         boolean coincide) {
    }

    @Schema(name = "CertificateReadingText")
    public record Text(@Schema(types = {"string", "null"}) String valor, @Schema(types = {"integer", "null"}) Integer pagina,
                       boolean dudoso) {
    }

    @Schema(name = "CertificateReadingDate")
    public record Date(@Schema(types = {"string", "null"}) LocalDate valor, @Schema(types = {"integer", "null"}) Integer pagina,
                       boolean dudoso) {
    }

    @Schema(name = "CertificateReadingUncertainty")
    public record Uncertainty(
            @Schema(description = "Nulo: la unidad leida no esta en el catalogo", types = {"string", "null"}) UUID idUnidad,
            @Schema(description = "Como aparece en el certificado") String unidadLeida,
            @Schema(description = "La mayor de los puntos de esa unidad; nula si no se pudo decidir", types = {"number", "null"})
            BigDecimal incertidumbre,
            @Schema(types = {"number", "null"}) BigDecimal factorCobertura,
            @Schema(types = {"integer", "null"}) Integer pagina,
            @Schema(description = "El punto del que salio", types = {"string", "null"}) String punto,
            int puntosLeidos,
            boolean dudoso,
            @Schema(types = {"string", "null"}) String nota) {
    }

    @Schema(name = "CertificateReadingProposal")
    public record Proposal(
            Serial serie, Text certificado, Text empresaCalibradora, Date fechaCalibracion, Text rango,
            Text resolucion, List<Uncertainty> incertidumbres) {
    }

    public static CertificateReadingResponse from(UploadedCertificate subida) {
        CertificateReading lectura = subida.lectura();
        CertificateFile archivo = subida.archivo();

        return new CertificateReadingResponse(lectura.getId(), lectura.getEstado().name(),
                lectura.getMotivo() == null ? null : lectura.getMotivo().name(),
                new File(archivo.huella(), archivo.nombre(), archivo.paginas(), archivo.tamanoBytes()),
                propuesta(lectura.getPropuesta()));
    }

    private static Proposal propuesta(CertificateProposal propuesta) {
        if (propuesta == null) {
            return null;
        }

        return new Proposal(
                new Serial(propuesta.serie().valor(), propuesta.serie().pagina(), propuesta.serie().coincide()),
                texto(propuesta.certificado()), texto(propuesta.empresaCalibradora()),
                new Date(propuesta.fechaCalibracion().valor(), propuesta.fechaCalibracion().pagina(),
                        propuesta.fechaCalibracion().dudoso()),
                texto(propuesta.rango()), texto(propuesta.resolucion()),
                propuesta.incertidumbres().stream().map(u -> new Uncertainty(u.idUnidad(), u.unidadLeida(),
                        u.incertidumbre(), u.factorCobertura(), u.pagina(), u.punto(), u.puntosLeidos(), u.dudoso(),
                        u.nota())).toList());
    }

    private static Text texto(CertificateProposal.Read<String> leido) {
        return new Text(leido.valor(), leido.pagina(), leido.dudoso());
    }
}
