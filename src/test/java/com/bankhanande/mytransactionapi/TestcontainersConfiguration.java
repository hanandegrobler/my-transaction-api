package com.bankhanande.mytransactionapi;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Starts throwaway Postgres, Kafka and Keycloak containers for the tests, using the same images as compose.yaml.
 * {@link ServiceConnection} points the app's datasource and Kafka settings at them, and {@link #keycloakIssuer} points
 * the token checks at the test Keycloak, which imports the same realm file as the local one.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    public static final String REALM = "my-transaction-api";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:19"));
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafkaContainer() {
        return new KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0"));
    }

    @Bean
    GenericContainer<?> keycloakContainer() {
        return new GenericContainer<>(DockerImageName.parse("keycloak/keycloak:26.8.2"))
                .withCommand("start-dev", "--import-realm")
                .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
                .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("keycloak/my-transaction-api-realm.json"),
                        "/opt/keycloak/data/import/my-transaction-api-realm.json")
                .withExposedPorts(8080)
                .waitingFor(Wait.forHttp("/realms/" + REALM).forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));
    }

    @Bean
    DynamicPropertyRegistrar keycloakIssuer(GenericContainer<?> keycloakContainer) {
        return registry -> registry.add(
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> "http://" + keycloakContainer.getHost() + ":" + keycloakContainer.getMappedPort(8080) + "/realms/"
                        + REALM);
    }
}
