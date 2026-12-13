package com.bankhanande.mytransactionapi.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRolesConverterTests {

    private final KeycloakRolesConverter converter = new KeycloakRolesConverter();

    @Test
    void turnsRealmRolesIntoSpringRoles() {
        Jwt jwt = token(Map.of("realm_access", Map.of("roles", List.of("support", "rules-admin"))));

        assertThat(converter.convert(jwt))
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_SUPPORT", "ROLE_RULES_ADMIN");
    }

    @Test
    void ignoresKeycloaksOwnRolesAndUnknownOnes() {
        Jwt jwt = token(Map.of(
                "realm_access",
                Map.of("roles", List.of("offline_access", "uma_authorization", "default-roles-x", "customer"))));

        assertThat(converter.convert(jwt))
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void givesNoRolesWhenTheTokenHasNone() {
        assertThat(converter.convert(token(Map.of("scope", "openid")))).isEmpty();
        assertThat(converter.convert(token(Map.of("realm_access", Map.of())))).isEmpty();
        assertThat(converter.convert(token(Map.of("realm_access", "not an object"))))
                .isEmpty();
    }

    private static Jwt token(Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256").subject("someone");
        claims.forEach(builder::claim);
        return builder.build();
    }
}
