package com.malphasos.malphasos.person.infrastructure.input.model.response;

import com.malphasos.malphasos.person.domain.person.PersonType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Schema(name = "PersonOverviewResponse", description = "Una pagina del listado de personas")
public record PersonOverviewResponse(
        List<Fila> filas,
        @Schema(description = "Cuantas personas cumplen la busqueda y el tipo, no cuantas trae esta pagina")
        long total,
        @Schema(description = "La pagina, empezando en cero") int pagina,
        int tamano,
        @Schema(description = "Cuantas personas hay de cada tipo, activas o no: no cambia con la busqueda")
        Map<PersonType, Long> porTipo) {

    @Schema(name = "PersonOverviewRow")
    public record Fila(
            UUID identificador,
            String cedula,
            String primerNombre,
            String segundoNombre,
            String primerApellido,
            String segundoApellido,
            PersonType tipoPersona,
            boolean estadoActivo,
            @Schema(description = "Su correo principal, o el primero activo; nulo si no tiene") String correo,
            @Schema(description = "Los clientes que supervisa, por razon social; nulo sin client.read")
            List<Cliente> clientes) {
    }

    @Schema(name = "PersonOverviewClient")
    public record Cliente(
            UUID idCliente,
            String razonSocial,
            @Schema(description = "El cargo con que se la nombro en ese cliente; nulo si no tiene") String cargo) {
    }
}
