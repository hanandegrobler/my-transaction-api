package com.bankhanande.mytransactionapi.security;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankhanande.mytransactionapi.IntegrationTest;
import com.bankhanande.mytransactionapi.category.repository.CategoryRepository;
import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Who may call what, with test tokens. {@link KeycloakLoginTests} does the same with real Keycloak tokens. */
@IntegrationTest
class SecurityRulesTests {

    // The tests share one database, so each test class uses its own client IDs (2300xxxx in this class)
    private static final int OWN_CLIENT = 23000001;

    private static final int OTHER_CLIENT = 23000002;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TransactionRepository transactions;

    @Autowired
    CategoryRepository categories;

    /** Without the default staff token the other tests use: each request here says who it is. */
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void refusesRequestsWithoutAToken() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary", OWN_CLIENT))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")));
        mvc.perform(get("/api/transactions/1")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/categories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/insights/uncategorised")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    void leavesHealthAndTheApiDescriptionOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void showsHealthDetailsOnlyToSupport() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/health").with(customer(OWN_CLIENT)))
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/health").with(role("SUPPORT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }

    @Test
    void letsACustomerReadOnlyTheirOwnClient() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary", OWN_CLIENT).with(customer(OWN_CLIENT)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/clients/{clientId}/transactions", OWN_CLIENT).with(customer(OWN_CLIENT)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/clients/{clientId}/summary", OTHER_CLIENT).with(customer(OWN_CLIENT)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/clients/{clientId}/recurring", OTHER_CLIENT).with(customer(OWN_CLIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesACustomerTokenWithoutAClientNumber() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary", OWN_CLIENT)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void hidesAnotherClientsTransactionFromACustomer() throws Exception {
        long own = save("SEC-OWN", OWN_CLIENT);
        long other = save("SEC-OTHER", OTHER_CLIENT);

        mvc.perform(get("/api/transactions/{id}", own).with(customer(OWN_CLIENT)))
                .andExpect(status().isOk());
        // The same answer as for a transaction that doesn't exist
        mvc.perform(get("/api/transactions/{id}", other).with(customer(OWN_CLIENT)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/transactions/{id}", other).with(role("SUPPORT"))).andExpect(status().isOk());
    }

    @Test
    void letsSupportReadAnyClientButNotTheRulesReport() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary", OTHER_CLIENT).with(role("SUPPORT")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/insights/uncategorised").with(role("SUPPORT"))).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").with(role("SUPPORT"))).andExpect(status().isOk());
    }

    @Test
    void letsOnlyRulesAdminsReadTheUncategorisedReport() throws Exception {
        mvc.perform(get("/api/insights/uncategorised").with(role("RULES_ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/insights/uncategorised").with(customer(OWN_CLIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void letsAnyValidTokenReadTheCategoriesButNothingElse() throws Exception {
        mvc.perform(get("/api/categories").with(jwt())).andExpect(status().isOk());
        mvc.perform(get("/api/clients/{clientId}/summary", OWN_CLIENT).with(jwt()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/transactions/1").with(jwt())).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").with(customer(OWN_CLIENT))).andExpect(status().isForbidden());
    }

    @Test
    void refusesPathsThatAreNotPartOfTheApi() throws Exception {
        mvc.perform(get("/api/admin").with(role("SUPPORT"))).andExpect(status().isForbidden());
    }

    private static JwtRequestPostProcessor customer(int clientNumber) {
        return jwt().jwt(token -> token.claim(Callers.CLIENT_NUMBER_CLAIM, String.valueOf(clientNumber)))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private long save(String reference, int clientId) {
        return transactions
                .save(new Transaction(
                        reference,
                        clientId,
                        "TEST",
                        BigDecimal.TEN,
                        Instant.parse("2026-08-01T08:00:00Z"),
                        "ZAR",
                        TransactionType.DEBIT,
                        null,
                        null,
                        null,
                        categories.findByCode("UNCATEGORISED").orElseThrow(),
                        null))
                .getId();
    }
}
