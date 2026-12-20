package com.malphasos.malphasos.person.infrastructure.output.identity;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.person.domain.exception.KeycloakConnectionException;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.admin.client.resource.UsersResource;

/**
 * Cerrar las sesiones al restablecer una contraseña (2026-12-18) cuando Keycloak falla de una forma inesperada (QA,
 * segunda ronda completa, 2026-12-20): el fallo no se traga, porque sin él la contraseña nueva saldría con las
 * sesiones viejas abiertas.
 */
class PersonIdentityAdapterQaTest {

    @Test
    @DisplayName("un fallo inesperado al cerrar las sesiones es un fallo de conexión, no un éxito")
    void falloInesperado() {
        Keycloak keycloak = mock(Keycloak.class);
        RealmResource realm = mock(RealmResource.class);
        UsersResource usuarios = mock(UsersResource.class);
        UserResource usuario = mock(UserResource.class);
        String userId = UUID.randomUUID().toString();
        when(keycloak.realm("malphasos")).thenReturn(realm);
        when(realm.users()).thenReturn(usuarios);
        when(usuarios.get(userId)).thenReturn(usuario);
        doThrow(new IllegalStateException("algo raro del cliente")).when(usuario).logout();

        PersonIdentityAdapter adapter = new PersonIdentityAdapter(keycloak, "malphasos");

        assertThatThrownBy(() -> adapter.closeSessions(userId)).isInstanceOf(KeycloakConnectionException.class);
    }
}
