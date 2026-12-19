package com.malphasos.malphasos.equipment.infrastructure.input.security;

import com.malphasos.malphasos.bootstrap.config.security.ApiAuthority;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * Quién ve el PDF del certificado de un patrón y sus certificados anteriores en la respuesta del patrón (V77, R11):
 * solo quien tiene {@code equipment-certificate.read}. El catálogo de patrones lo leen también las cuentas de los
 * clientes, con {@code equipment.read}, y el certificado es de la empresa.
 *
 * <p>Se decide aquí, en la entrada, y no en la aplicación ni en el dominio, que no conocen la sesión: a quien no puede
 * verlos no se le consultan. Sin seguridad —solo en desarrollo— no hay sesión que mirar y se ven, como el resto.
 */
@Component
public class CertificateVisibility {

    private final boolean seguridadActiva;

    public CertificateVisibility(@Value("${app.security.enabled:true}") boolean seguridadActiva) {
        this.seguridadActiva = seguridadActiva;
    }

    public boolean puedeVer(Authentication autenticacion) {
        if (autenticacion == null || autenticacion instanceof AnonymousAuthenticationToken
                || !autenticacion.isAuthenticated()) {
            return !seguridadActiva;
        }

        return autenticacion.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(ApiAuthority.EQUIPMENT_CERTIFICATE_READ::equals);
    }
}
