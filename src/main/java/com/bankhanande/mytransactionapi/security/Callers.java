package com.bankhanande.mytransactionapi.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/** Decides whose transactions a caller may read. */
public final class Callers {

    /** The token claim with a customer's 8-digit client number. Keycloak takes it from the user's client_number. */
    public static final String CLIENT_NUMBER_CLAIM = "client_number";

    private Callers() {}

    /**
     * Support staff and systems may read any client. A customer may read only the client number in their token. Anyone
     * else may read nothing.
     */
    public static boolean canRead(Authentication caller, String clientId) {
        if (caller == null || !caller.isAuthenticated()) {
            return false;
        }
        if (hasRole(caller, Roles.SUPPORT)) {
            return true;
        }
        return hasRole(caller, Roles.CUSTOMER)
                && caller.getPrincipal() instanceof Jwt jwt
                && clientId != null
                && clientId.equals(jwt.getClaimAsString(CLIENT_NUMBER_CLAIM));
    }

    public static boolean canRead(Authentication caller, int clientId) {
        return canRead(caller, String.valueOf(clientId));
    }

    private static boolean hasRole(Authentication caller, String role) {
        String authority = "ROLE_" + role;
        return caller.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
