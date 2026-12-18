package com.malphasos.malphasos.client.infrastructure.input.model.response;

import com.malphasos.malphasos.client.domain.client.IdentificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

@Builder
@Schema(name = "ClientResponse")
public record ClientResponse(
        UUID id,
        String documento,
        IdentificationType tipoIdentificacion,
        String razonSocial,
        @Schema(description = "Encabeza el numero de sus hojas de vida", example = "CDN") String sigla,
        UUID idPais,
        boolean estadoActivo,
        @Schema(description = "Sus correos en el orden de registro; los anteriores a V72, en el orden en que los"
                + " imprimia su ultimo informe. Tambien los retirados (V72)")
        List<ContactResponse> correos,
        @Schema(description = "Los correos que salen en sus informes y hojas de vida, por su identificador y como "
                + "mucho 2: los escogidos o, si no hay ninguno escogido, los dos primeros vigentes de correos (V72, V76)")
        List<UUID> correosEnDocumentos,
        @Schema(description = "Sus telefonos en el orden de registro (V76). Tambien los retirados")
        List<ContactResponse> telefonos,
        @Schema(description = "Los telefonos que salen en sus informes y hojas de vida, con la misma regla que "
                + "correosEnDocumentos (V76)")
        List<UUID> telefonosEnDocumentos,
        @Schema(description = "Quienes lo supervisan: tienen cuenta, ven lo de este cliente y aprueban sus ordenes")
        List<SupervisorResponse> supervisores) {

    @Schema(name = "ClientSupervisorResponse")
    public record SupervisorResponse(
            UUID idPersona,
            @Schema(description = "Su nombre completo, para que quien lee el cliente lo nombre sin leer "
                    + "personas (2026-11-02); nulo si la ficha no existe", example = "Luis Pena")
            String nombre,
            @Schema(description = "Como se le nombra en los documentos; nulo, sin cargo",
                    example = "Ingeniero biomedico")
            String cargo) {
    }
}
