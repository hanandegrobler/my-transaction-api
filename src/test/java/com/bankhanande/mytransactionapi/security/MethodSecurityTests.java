package com.bankhanande.mytransactionapi.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankhanande.mytransactionapi.IntegrationTest;
import com.bankhanande.mytransactionapi.category.controller.CategoryController;
import com.bankhanande.mytransactionapi.insights.controller.CategorisationInsightsController;
import com.bankhanande.mytransactionapi.insights.controller.ClientInsightsController;
import com.bankhanande.mytransactionapi.transaction.controller.TransactionController;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The {@code @PreAuthorize} rules on the controllers. These call the controllers directly, without the URL rules in
 * {@link SecurityConfig}, to show the annotations refuse on their own. {@link SecurityRulesTests} covers both together
 * through HTTP.
 */
@IntegrationTest
class MethodSecurityTests {

    // The tests share one database, so each test class uses its own client IDs (2301xxxx in this class)
    private static final int OWN_CLIENT = 23010001;

    private static final int OTHER_CLIENT = 23010002;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping endpoints;

    @Autowired
    ClientInsightsController clientInsights;

    @Autowired
    CategorisationInsightsController categorisationInsights;

    @Autowired
    TransactionController transactions;

    @Autowired
    CategoryController categories;

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void everyEndpointHasAnAccessRule() {
        var ours = endpoints.getHandlerMethods().entrySet().stream()
                .filter(e -> e.getValue().getBeanType().getPackageName().startsWith("com.bankhanande"))
                .toList();
        List<String> withoutRule = ours.stream()
                .filter(e -> !AnnotatedElementUtils.hasAnnotation(e.getValue().getMethod(), PreAuthorize.class)
                        && !AnnotatedElementUtils.hasAnnotation(e.getValue().getBeanType(), PreAuthorize.class))
                .map(e -> e.getKey().toString())
                .toList();

        // Guards the check itself: it must see the app's endpoints (11 today), or it would pass with nothing to check
        assertThat(ours).hasSizeGreaterThanOrEqualTo(11);
        assertThat(withoutRule)
                .as("Endpoints without @PreAuthorize: add one, on the method or its class")
                .isEmpty();
    }

    @Test
    void letsACustomerReadOnlyTheirOwnClient() {
        signIn(customer(OWN_CLIENT));

        assertThat(clientInsights.recurring(OWN_CLIENT).clientId()).isEqualTo(OWN_CLIENT);
        assertThatThrownBy(() -> clientInsights.recurring(OTHER_CLIENT))
                .isInstanceOf(AuthorizationDeniedException.class);
    }

    @Test
    void letsSupportReadAnyClientButNotTheRulesReport() {
        signIn(withRoles("SUPPORT"));

        assertThat(clientInsights.recurring(OTHER_CLIENT).clientId()).isEqualTo(OTHER_CLIENT);
        assertThatThrownBy(() -> categorisationInsights.uncategorised(null, null, 20))
                .isInstanceOf(AuthorizationDeniedException.class);
    }

    @Test
    void refusesTransactionsToATokenWithoutARole() {
        Authentication noRole = withRoles();
        signIn(noRole);

        assertThatThrownBy(() -> transactions.findById(1L, noRole)).isInstanceOf(AuthorizationDeniedException.class);
    }

    @Test
    void refusesEverythingWithoutAToken() {
        assertThatThrownBy(() -> categories.findAll()).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }

    private static void signIn(Authentication caller) {
        SecurityContextHolder.getContext().setAuthentication(caller);
    }

    private static Authentication customer(int clientNumber) {
        return token(Map.of(Callers.CLIENT_NUMBER_CLAIM, String.valueOf(clientNumber)), "CUSTOMER");
    }

    private static Authentication withRoles(String... roles) {
        return token(Map.of(), roles);
    }

    private static Authentication token(Map<String, Object> claims, String... roles) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("test-user")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claims(c -> c.putAll(claims))
                .build();
        return new JwtAuthenticationToken(
                jwt,
                Arrays.stream(roles)
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                        .toList());
    }
}
