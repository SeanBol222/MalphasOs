package com.malphasos.malphasos.person.application.ports.output;

import com.malphasos.malphasos.person.application.model.identity.PersonIdentityProfile;
import com.malphasos.malphasos.person.application.model.identity.PersonIdentityRequest;
import com.malphasos.malphasos.person.domain.exception.KeycloakUserNotFoundException;
import com.malphasos.malphasos.person.domain.person.RoleType;
import java.util.Optional;

/**
 * Puerto de salida hacia el proveedor de identidad, donde viven los usuarios con los que se accede
 * al sistema.
 *
 * <p>El registro de una persona con acceso implica dos escrituras en sistemas distintos: el usuario
 * en el proveedor de identidad y la persona en la base de datos. No hay transacción que abarque a
 * ambos, así que quien orqueste la operación debe deshacer el usuario si la persistencia falla, y
 * ordenar las llamadas de modo que un fallo a mitad de camino deje el sistema cerrado y no abierto.
 */
public interface PersonIdentityPort {

    /**
     * Crea el usuario y lo asigna al grupo correspondiente al rol.
     *
     * @return identificador del usuario creado en el proveedor de identidad
     */
    String createUser(PersonIdentityRequest request, RoleType roleType);

    /**
     * Elimina un usuario. Se usa para deshacer un alta cuya persistencia falló, cuando el usuario
     * acaba de crearse y no tiene historial que valga la pena conservar.
     */
    void deleteUser(String userId);

    /**
     * Retira el acceso de un usuario sin borrarlo: deja de poder autenticarse y de renovar sus
     * credenciales, pero la cuenta y su historial siguen existiendo.
     *
     * <p>Es la contraparte del borrado lógico de la base de datos, y por eso no se usa
     * {@link #deleteUser}: el identificador de la persona <em>es</em> el del usuario, de modo que
     * borrar la cuenta rompería para siempre esa correspondencia —volver a crearla daría un
     * identificador distinto del que la persona ya tiene almacenado.
     *
     * <p>Es idempotente: deshabilitar un usuario ya deshabilitado no falla ni cambia nada.
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     */
    void disableUser(String userId);

    /**
     * Devuelve el acceso a un usuario deshabilitado (2026-11-22): la contraparte de
     * {@link #disableUser}, para reactivar a una persona retirada. La cuenta y su contraseña son las
     * de antes.
     *
     * <p>Es idempotente: habilitar un usuario ya habilitado no falla ni cambia nada.
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     */
    void enableUser(String userId);

    /**
     * Actualiza en el proveedor de identidad los datos personales que también guarda la aplicación.
     *
     * <p>Solo viaja lo que aparece en {@link PersonIdentityProfile}: ni el nombre de usuario, ni el
     * correo, ni la contraseña.
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     */
    void updateUserProfile(String userId, PersonIdentityProfile profile);

    /**
     * Cambia el correo de la cuenta (V40, 2026-10-17): el que la ficha marca como principal.
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     * @throws com.malphasos.malphasos.person.domain.exception.KeycloakEmailInUseException si otra
     *     cuenta ya usa ese correo
     */
    void updateUserEmail(String userId, String email);

    /**
     * El correo que tiene hoy la cuenta, o vacío si no hay cuenta con ese identificador. Lo usa el
     * conciliador que marca el principal de las fichas anteriores a V40.
     */
    Optional<String> findUserEmail(String userId);

    /**
     * El nombre de usuario de la cuenta, o vacío si no hay cuenta con ese identificador. Es como se
     * sabe si una ficha tiene cuenta (2026-11-02): el correo no sirve, porque una cuenta puede no
     * tenerlo.
     */
    Optional<String> findUserName(String userId);

    /**
     * Pone una contraseña <b>temporal</b>: al entrar con ella, Keycloak obliga a cambiarla. Es como un
     * administrador resuelve una contraseña olvidada sin servidor de correo (2026-10-17).
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     * @throws com.malphasos.malphasos.person.domain.exception.KeycloakPasswordRejectedException si
     *     la contraseña no cumple la política del realm
     */
    void resetPassword(String userId, String temporaryPassword);

    /**
     * Cierra todas las sesiones abiertas del usuario (2026-12-18): quien estaba dentro tiene que volver a
     * entrar. Se usa al restablecer la contraseña, porque restablecerla puede ser justo para sacar a alguien.
     *
     * <p>Como deshabilitar, no invalida los tokens de acceso ya emitidos —este servicio los valida solo por la
     * firma—: caducan solos, en cinco minutos con el realm de desarrollo. Lo que corta es la renovación.
     *
     * @throws KeycloakUserNotFoundException si no hay ningún usuario con ese identificador
     */
    void closeSessions(String userId);

    /**
     * Deja al usuario en el grupo que le corresponde, y en ninguno más.
     *
     * <p>Existe porque cambiar el tipo de una persona **no movía su cuenta de grupo**: quien dejaba
     * de ser ingeniero conservaba sus permisos, y desde que hay filtrado por dueño también pasaba lo
     * contrario —un representante al que se le cambia el tipo perdía el filtro sin perder su grupo—.
     * La fila y la identidad decían cosas distintas, y el sistema creía las dos a la vez.
     *
     * <p><b>Un {@code roleType} nulo significa «en ningún grupo»</b>, no «déjalo como está». Es el
     * caso de un encargado, que por definición no accede al sistema: la cuenta queda sin ninguna
     * autoridad y toda llamada suya responde 403. Quién corresponde a cada tipo lo decide la capa de
     * aplicación y no este puerto, que sigue hablando de {@link RoleType} y no de
     * {@code PersonType}: son dos vocabularios distintos a propósito.
     *
     * <p>Es idempotente: si el usuario ya está donde debe, no se toca nada.
     */
    void syncGroup(String userId, RoleType roleType);
}
