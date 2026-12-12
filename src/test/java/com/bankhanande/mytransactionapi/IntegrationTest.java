package com.bankhanande.mytransactionapi;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/**
 * Starts the whole app against the Testcontainers database, Kafka and Keycloak, served over HTTPS on a random port
 * ({@link TestTlsInitializer}). Tests mostly call it through MockMvc. Every test class uses the same setup, so Spring
 * reuses one app and one set of containers for all of them.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            // Tests don't need Grafana: don't send metrics, traces or logs to it
            "management.otlp.metrics.export.enabled=false",
            "management.tracing.export.otlp.enabled=false",
            "management.logging.export.otlp.enabled=false"
        })
@AutoConfigureMockMvc
// Not the local profile: no certificates from certs/, plain connections to the test containers
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestTlsInitializer.class)
@Import({TestcontainersConfiguration.class, TestSecurityConfiguration.class})
public @interface IntegrationTest {}
