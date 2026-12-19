package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Schema(name = "ReferenceStandardResponse")
public record ReferenceStandardResponse(
        UUID id,
        String nombre,
        String marca,
        String serie,
        String certificado,
        LocalDate vencimientoCertificado,
        String modelo,
        String codigoInterno,
        String rango,
        String resolucion,
        LocalDate fechaCalibracion,
        String empresaCalibradora,
        boolean estadoActivo,
        @Schema(description = "Lo que declara el certificado vigente, una por unidad (V70); vacía si no declara ninguna")
        List<UncertaintyResponse> incertidumbres,
        @Schema(description = "El PDF del certificado vigente (V77); nulo si no se ha subido o si el certificado"
                + " se escribió a mano", types = {"object", "null"})
        CertificatePdfResponse certificadoPdf,
        @Schema(description = "Los certificados que tuvo antes del vigente (V77), el más reciente primero; vacía si"
                + " no tuvo ninguno")
        List<PreviousCertificateResponse> certificadosAnteriores) {

    @Schema(name = "StandardUncertaintyResponse")
    public record UncertaintyResponse(UUID idUnidad, BigDecimal incertidumbre, BigDecimal factorCobertura) {
    }

    @Schema(name = "StandardCertificatePdfResponse")
    public record CertificatePdfResponse(
            String huella,
            String nombre,
            int paginas,
            int tamanoBytes,
            Instant subido,
            @Schema(description = "El nombre de quien lo subió; nulo si fue un SuperUsuario sin ficha", types = {"string", "null"})
            String subidoPor) {
    }

    @Schema(name = "PreviousCertificateFileResponse")
    public record PreviousCertificateFileResponse(String huella, String nombre, int paginas, int tamanoBytes) {
    }

    @Schema(name = "PreviousCertificateResponse")
    public record PreviousCertificateResponse(
            UUID id,
            String certificado,
            @Schema(types = {"string", "null"}) String empresaCalibradora,
            @Schema(types = {"string", "null"}) LocalDate fechaCalibracion,
            LocalDate vencimiento,
            @Schema(description = "Cuándo salió al renovar") Instant reemplazado,
            @Schema(description = "Su PDF; nulo si se había escrito a mano", types = {"object", "null"})
            PreviousCertificateFileResponse pdf) {
    }

    /** Sin certificados en PDF ni anteriores: para lo que no los consulta. */
    public static ReferenceStandardResponse from(ReferenceStandard patron) {
        return from(patron, StandardCertificates.NINGUNO);
    }

    public static ReferenceStandardResponse from(ReferenceStandard patron, StandardCertificates certificados) {
        StandardCertificates suyos = certificados == null ? StandardCertificates.NINGUNO : certificados;
        ReferenceStandardSheet ficha = patron.getFicha();
        return new ReferenceStandardResponse(patron.getId(), patron.getNombre(), patron.getMarca(),
                patron.getSerie(), patron.getCertificado(), patron.getVencimientoCertificado(), ficha.modelo(),
                ficha.codigoInterno(), ficha.rango(), ficha.resolucion(), ficha.fechaCalibracion(),
                ficha.empresaCalibradora(), patron.isEstadoActivo(),
                patron.getIncertidumbres().stream()
                        .sorted(Comparator.comparing(incertidumbre -> incertidumbre.idUnidad().toString()))
                        .map(incertidumbre -> new UncertaintyResponse(
                                incertidumbre.idUnidad(), sinCeros(incertidumbre.incertidumbre()),
                                sinCeros(incertidumbre.factorCobertura())))
                        .toList(),
                pdfVigente(suyos),
                suyos.anteriores().stream().map(ReferenceStandardResponse::anterior).toList());
    }

    private static CertificatePdfResponse pdfVigente(StandardCertificates certificados) {
        CertificateFile pdf = certificados.pdfVigente();

        return pdf == null ? null : new CertificatePdfResponse(pdf.huella(), pdf.nombre(), pdf.paginas(),
                pdf.tamanoBytes(), pdf.subido(), certificados.subidoPor());
    }

    private static PreviousCertificateResponse anterior(StandardCertificates.Previous previo) {
        PreviousCertificate certificado = previo.certificado();
        CertificateFile pdf = previo.pdf();

        return new PreviousCertificateResponse(certificado.id(), certificado.certificado(),
                certificado.empresaCalibradora(), certificado.fechaCalibracion(), certificado.vencimiento(),
                certificado.reemplazado(), pdf == null ? null
                        : new PreviousCertificateFileResponse(pdf.huella(), pdf.nombre(), pdf.paginas(),
                                pdf.tamanoBytes()));
    }

    /** 0,500000 se lee 0.5 y 2,00 se lee 2: la escala de la base no es un dato. */
    private static BigDecimal sinCeros(BigDecimal valor) {
        BigDecimal limpio = valor.stripTrailingZeros();

        return limpio.scale() < 0 ? limpio.setScale(0) : limpio;
    }

    public static List<ReferenceStandardResponse> fromList(
            List<ReferenceStandard> patrones, Map<UUID, StandardCertificates> certificados) {
        return patrones.stream().map(patron -> from(patron, certificados.get(patron.getId()))).toList();
    }
}
