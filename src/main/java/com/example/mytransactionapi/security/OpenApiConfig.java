package com.example.mytransactionapi.security;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

	@Bean
	OpenAPI openApi(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer) {
		String tokenUrl = issuer + "/protocol/openid-connect/token";
		OAuthFlows flows = new OAuthFlows()
				.authorizationCode(new OAuthFlow()
						.authorizationUrl(issuer + "/protocol/openid-connect/auth")
						.tokenUrl(tokenUrl))
				.clientCredentials(new OAuthFlow().tokenUrl(tokenUrl));
		return new OpenAPI()
				.components(new Components().addSecuritySchemes("keycloak",
						new SecurityScheme().type(SecurityScheme.Type.OAUTH2).flows(flows)))
				.addSecurityItem(new SecurityRequirement().addList("keycloak"));
	}
}
