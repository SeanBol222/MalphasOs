package com.malphasos.malphasos.client.infrastructure.input.rest;

import com.malphasos.malphasos.client.application.ports.input.ClientServicePort;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AppointSupervisorCommand;
import com.malphasos.malphasos.client.application.services.client.commands.ChooseDocumentContactsCommand;
import com.malphasos.malphasos.client.application.services.client.commands.CreateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.DeactivateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveSupervisorCommand;
import com.malphasos.malphasos.client.application.services.client.commands.UpdateClientCommand;
import com.malphasos.malphasos.client.infrastructure.input.mapper.ClientRestMapper;
import com.malphasos.malphasos.client.infrastructure.input.model.request.ClientCreateRequest;
import com.malphasos.malphasos.client.infrastructure.input.model.request.ClientUpdateRequest;
import com.malphasos.malphasos.client.infrastructure.input.model.request.ContactRequest;
import com.malphasos.malphasos.client.infrastructure.input.model.request.DocumentContactsRequest;
import com.malphasos.malphasos.client.infrastructure.input.model.request.SupervisorRequest;
import com.malphasos.malphasos.client.infrastructure.input.model.response.ClientResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API de clientes, con sus contactos y sus representantes legales.
 *
 * <p>Los contactos y los representantes cuelgan de la ruta del cliente porque no existen sin él. En
 * el original los correos del cliente colgaban de rutas propias y se creaban con {@code PUT}, como
 * si tuvieran vida aparte.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/clients")
@Tag(name = "Client", description = "Gestion de clientes")
public class ClientRestAdapter {

    private final ClientServicePort clientServicePort;
    private final ClientRestMapper clientRestMapper;

    /**
     * Quién llama se traduce aquí a un alcance de lectura, y no más abajo.
     *
     * <p>Es la frontera: en esta capa ya se autorizaba con {@code @PreAuthorize}, de modo que es
     * donde corresponde mirar la autenticación. El caso de uso recibe el resultado como un valor y
     * sigue sin saber quién pregunta.
     */
    private final ReadScopeResolver readScopeResolver;

    @Operation(summary = "Listar todos los clientes")
    @PreAuthorize("hasAuthority('client.read')")
    @GetMapping
    public List<ClientResponse> getAllClients(Authentication autenticacion) {
        return clientRestMapper.toClientResponseList(
                clientServicePort.findAll(readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Obtener un cliente por su identificador")
    @PreAuthorize("hasAuthority('client.read')")
    @GetMapping("/{id}")
    public ClientResponse getClientById(
            @Parameter(description = "Identificador del cliente") @PathVariable UUID id,
            Authentication autenticacion) {

        return clientRestMapper.toResponse(
                clientServicePort.findById(id, readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Registrar un cliente")
    @PreAuthorize("hasAuthority('client.write')")
    @PostMapping
    public ResponseEntity<ClientResponse> createClient(
            @Valid @RequestBody ClientCreateRequest request) {

        ClientResponse creado = clientRestMapper.toResponse(
                clientServicePort.create(new CreateClientCommand(
                        request.documento(),
                        request.tipoIdentificacion(),
                        request.razonSocial(),
                        request.idPais())));

        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    @Operation(
            summary = "Cambiar los datos de un cliente",
            description = "Los campos ausentes conservan su valor. El documento no se puede cambiar."
                    + " Si la razon social cambia, las siglas se recalculan: nadie las escribe.")
    @PreAuthorize("hasAuthority('client.write')")
    @PatchMapping("/{id}")
    public ClientResponse updateClient(
            @PathVariable UUID id, @Valid @RequestBody ClientUpdateRequest request) {

        return clientRestMapper.toResponse(clientServicePort.update(
                new UpdateClientCommand(id, request.razonSocial(), request.idPais())));
    }

    @Operation(summary = "Retirar un cliente", description = "No lo borra: lo deja inactivo.")
    @PreAuthorize("hasAuthority('client.delete')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateClient(@PathVariable UUID id) {
        clientServicePort.deactivate(new DeactivateClientCommand(id));
    }

    @Operation(summary = "Agregar un correo de contacto")
    @PreAuthorize("hasAuthority('client.write')")
    @PostMapping("/{id}/emails")
    public ResponseEntity<ClientResponse> addEmail(
            @PathVariable UUID id, @Valid @RequestBody ContactRequest request) {

        ClientResponse actualizado = clientRestMapper.toResponse(
                clientServicePort.addEmail(new AddClientEmailCommand(id, request.valor())));

        return ResponseEntity.status(HttpStatus.CREATED).body(actualizado);
    }

    @Operation(summary = "Retirar un correo", description = "Lo deja inactivo, no lo borra.")
    @PreAuthorize("hasAuthority('client.write')")
    @DeleteMapping("/{id}/emails/{idCorreo}")
    public ClientResponse removeEmail(@PathVariable UUID id, @PathVariable UUID idCorreo) {
        return clientRestMapper.toResponse(
                clientServicePort.removeEmail(new RemoveClientEmailCommand(id, idCorreo)));
    }

    @Operation(summary = "Agregar un telefono de contacto")
    @PreAuthorize("hasAuthority('client.write')")
    @PostMapping("/{id}/phones")
    public ResponseEntity<ClientResponse> addPhone(
            @PathVariable UUID id, @Valid @RequestBody ContactRequest request) {

        ClientResponse actualizado = clientRestMapper.toResponse(
                clientServicePort.addPhone(new AddClientPhoneCommand(id, request.valor())));

        return ResponseEntity.status(HttpStatus.CREATED).body(actualizado);
    }

    @Operation(summary = "Retirar un telefono", description = "Lo deja inactivo, no lo borra.")
    @PreAuthorize("hasAuthority('client.write')")
    @DeleteMapping("/{id}/phones/{idTelefono}")
    public ClientResponse removePhone(@PathVariable UUID id, @PathVariable UUID idTelefono) {
        return clientRestMapper.toResponse(
                clientServicePort.removePhone(new RemoveClientPhoneCommand(id, idTelefono)));
    }

    @Operation(
            summary = "Escoger que contactos salen en los documentos",
            description = "Como mucho 2 telefonos y 2 correos, vigentes y de este cliente (V76). Reemplaza la "
                    + "eleccion entera: quedan escogidos los nombrados y dejan de estarlo los demas. Una lista vacia "
                    + "es que nadie escoge esa clase de contacto, y salen los dos primeros vigentes. Vale para la "
                    + "hoja de vida y los informes, tambien los ya cerrados al imprimirse.")
    @PreAuthorize("hasAuthority('client.write')")
    @PatchMapping("/{id}/document-contacts")
    public ClientResponse chooseDocumentContacts(
            @PathVariable UUID id, @Valid @RequestBody DocumentContactsRequest request) {

        return clientRestMapper.toResponse(clientServicePort.chooseDocumentContacts(
                new ChooseDocumentContactsCommand(id, request.idsTelefonos(), request.idsCorreos())));
    }

    @Operation(
            summary = "Nombrar supervisor",
            description = "La persona debe existir y ser SUPERVISOR. Supervisar es tener cuenta, ver lo de "
                    + "este cliente y aprobar sus ordenes, en todas sus sedes. Una persona puede supervisar "
                    + "a varios clientes. Nombrar de nuevo a quien ya lo es le cambia el cargo.")
    @PreAuthorize("hasAuthority('client.write')")
    @PostMapping("/{id}/supervisors/{idPersona}")
    public ResponseEntity<ClientResponse> appointSupervisor(
            @PathVariable UUID id,
            @PathVariable UUID idPersona,
            @Valid @RequestBody(required = false) SupervisorRequest request) {

        ClientResponse actualizado = clientRestMapper.toResponse(
                clientServicePort.appointSupervisor(
                        new AppointSupervisorCommand(id, idPersona, cargoDe(request))));

        return ResponseEntity.status(HttpStatus.CREATED).body(actualizado);
    }

    @Operation(summary = "Cambiar el cargo de un supervisor", description = "Debe supervisar ya a este cliente.")
    @PreAuthorize("hasAuthority('client.write')")
    @PatchMapping("/{id}/supervisors/{idPersona}")
    public ClientResponse changeSupervisorTitle(
            @PathVariable UUID id, @PathVariable UUID idPersona, @Valid @RequestBody SupervisorRequest request) {

        return clientRestMapper.toResponse(
                clientServicePort.changeSupervisorTitle(
                        new AppointSupervisorCommand(id, idPersona, cargoDe(request))));
    }

    @Operation(summary = "Retirar a un supervisor", description = "Pierde en el acto lo que veia de este cliente.")
    @PreAuthorize("hasAuthority('client.write')")
    @DeleteMapping("/{id}/supervisors/{idPersona}")
    public ClientResponse removeSupervisor(@PathVariable UUID id, @PathVariable UUID idPersona) {
        return clientRestMapper.toResponse(
                clientServicePort.removeSupervisor(new RemoveSupervisorCommand(id, idPersona)));
    }

    private static String cargoDe(SupervisorRequest request) {
        return request == null ? null : request.cargo();
    }
}
