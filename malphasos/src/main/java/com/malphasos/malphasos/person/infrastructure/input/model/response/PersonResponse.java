package com.malphasos.malphasos.person.infrastructure.input.model.response;

import com.malphasos.malphasos.person.domain.person.PersonType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * Persona tal como se devuelve al cliente.
 *
 * <p>No expone credenciales. La contraseña temporal que el sistema genera al crear una cuenta
 * (2026-12-18) viaja aparte y una sola vez, en {@link PersonCredentialsResponse}.
 */
@Builder
@Schema(name = "PersonResponse")
public record PersonResponse(
        UUID identificador,
        String cedula,
        String primerNombre,
        String segundoNombre,
        String primerApellido,
        String segundoApellido,
        PersonType tipoPersona,
        boolean estadoActivo,
        List<EmailPersonResponse> emailPersonList,
        List<PhonePersonResponse> phonePersonList) {
}
