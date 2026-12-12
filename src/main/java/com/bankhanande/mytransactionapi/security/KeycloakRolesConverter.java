package com.bankhanande.mytransactionapi.security;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns the realm roles Keycloak puts in a token ({@code "realm_access": {"roles": ["rules-admin"]}}) into Spring
 * Security roles (ROLE_RULES_ADMIN). Roles of other clients and Keycloak's own default roles are ignored.
 */
final class KeycloakRolesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final List<String> KNOWN = List.of(Roles.CUSTOMER, Roles.SUPPORT, Roles.RULES_ADMIN);

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (!(jwt.getClaims().get("realm_access") instanceof Map<?, ?> realmAccess)
                || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(role -> role.toString().toUpperCase(Locale.ROOT).replace('-', '_'))
                .filter(KNOWN::contains)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }
}
