package com.malphasos.malphasos.person.application.model.overview;

import java.util.UUID;

/**
 * Un cliente que una persona supervisa, con el cargo con que se la nombró en él (2026-12-04).
 *
 * @param cargo nulo si se la nombró sin cargo
 */
public record SupervisedClient(UUID idCliente, String razonSocial, String cargo) {
}
