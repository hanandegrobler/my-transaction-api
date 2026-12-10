package com.example.mytransactionapi.observability;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Counts API calls by calling application (the token's "azp" claim, such as
 * savings-service), endpoint and status, as the metric "api.calls".
 */
@Configuration
public class ApiCallMetrics implements WebMvcConfigurer {

	private final MeterRegistry registry;

	public ApiCallMetrics(MeterRegistry registry) {
		this.registry = registry;
	}

	@Override
	public void addInterceptors(InterceptorRegistry interceptors) {
		interceptors.addInterceptor(new HandlerInterceptor() {
			@Override
			public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
					Exception ex) {
				Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
				registry.counter("api.calls",
						"caller", caller(),
						"uri", pattern != null ? pattern.toString() : "UNKNOWN",
						"status", String.valueOf(response.getStatus()))
					.increment();
			}
		}).addPathPatterns("/api/**");
	}

	private static String caller() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwt) {
			String azp = jwt.getToken().getClaimAsString("azp");
			return azp != null ? azp : "unknown";
		}
		return "anonymous";
	}
}
