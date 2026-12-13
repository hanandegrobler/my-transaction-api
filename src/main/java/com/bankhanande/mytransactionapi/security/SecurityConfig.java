package com.bankhanande.mytransactionapi.security;

import jakarta.servlet.DispatcherType;
import java.net.http.HttpClient;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.client.RestTemplate;

/**
 * The API is an OAuth 2.0 resource server: every request needs a token from Keycloak, checked for its signature,
 * expiry, issuer and audience (spring.security.oauth2.resourceserver.jwt in application.yml). Then:
 *
 * <ul>
 *   <li>/api/clients/{clientId}/**: support staff and systems for any client, customers for their own
 *   <li>/api/transactions/{id}: customers and support; the controller hides other clients' transactions
 *   <li>/api/insights/**: rules admins
 *   <li>/api/categories: anyone with a valid token
 *   <li>health, info, Swagger UI and the OpenAPI description: open; other actuator endpoints: support
 *   <li>anything else: refused
 * </ul>
 *
 * <p>Each controller method also carries the same rule as {@code @PreAuthorize} (switched on by
 * {@link EnableMethodSecurity}), so the rule sits next to the code it protects, and a method moved to another path
 * keeps it. Both must allow a request.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                        // Error pages and forwards follow the rules of the request that caused them
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD)
                        .permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                        .permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                        .permitAll()
                        .requestMatchers("/actuator/**")
                        .hasRole(Roles.SUPPORT)
                        .requestMatchers("/api/insights/**")
                        .hasRole(Roles.RULES_ADMIN)
                        .requestMatchers("/api/clients/{clientId}/**")
                        .access(new ClientAccessAuthorizationManager())
                        .requestMatchers("/api/transactions/**")
                        .hasAnyRole(Roles.CUSTOMER, Roles.SUPPORT)
                        .requestMatchers("/api/categories")
                        .authenticated()
                        .anyRequest()
                        .denyAll())
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter())))
                // Tokens, not cookies: no sessions, and no cross-site request forgery to protect against
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .headers(Customizer.withDefaults());
        return http.build();
    }

    /**
     * Checks each token's signature (with Keycloak's public keys, fetched once and cached), expiry, issuer and audience.
     * Defined here rather than left to Spring Boot so the keys can be fetched over TLS from a server signed by a CA the
     * JVM doesn't know: app.security.issuer-trust-bundle names an SSL bundle to trust (the local CA in development).
     */
    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.audiences}") List<String> audiences,
            @Value("${app.security.issuer-trust-bundle:}") String trustBundle,
            SslBundles sslBundles) {
        RestTemplate keyFetcher = trustBundle.isBlank()
                ? new RestTemplate()
                : new RestTemplate(new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                        .sslContext(sslBundles.getBundle(trustBundle).createSslContext())
                        .build()));
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(issuer + "/protocol/openid-connect/certs")
                .restOperations(keyFetcher)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(
                        JwtClaimNames.AUD, aud -> aud != null && aud.stream().anyMatch(audiences::contains))));
        return decoder;
    }

    private static JwtAuthenticationConverter jwtConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRolesConverter());
        // Logs and Authentication.getName() show the Keycloak username, not its internal user id
        converter.setPrincipalClaimName("preferred_username");
        return converter;
    }
}
