package com.bankhanande.mytransactionapi;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Most tests are about what the API returns, not who may call it. Their MockMvc sends a token with the support and
 * rules-admin roles by default, so they can call every endpoint. A test can still send its own token, which wins.
 * The access rules are tested by the security tests, which build a MockMvc without this default.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSecurityConfiguration {

    @Bean
    MockMvcBuilderCustomizer staffTokenByDefault() {
        return builder -> builder.defaultRequest(get("/").with(jwt().authorities(
                        new SimpleGrantedAuthority("ROLE_SUPPORT"), new SimpleGrantedAuthority("ROLE_RULES_ADMIN"))));
    }
}
