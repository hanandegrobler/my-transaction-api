package com.bankhanande.mytransactionapi;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * Serves the test app over HTTPS, as in local development, with a throwaway certificate for localhost that keytool (part
 * of the JDK) creates before the app starts. The certificate is written to target/test-tls, so the tests need nothing
 * from certs/ and run the same in CI. Containers in the tests use plain connections.
 */
public class TestTlsInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final Path DIRECTORY = Path.of("target", "test-tls");

    public static final Path KEYSTORE = DIRECTORY.resolve("server.p12");

    public static final Path CERTIFICATE = DIRECTORY.resolve("server.crt");

    public static final String PASSWORD = "test-only";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        createCertificate();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "test-tls",
                        Map.of(
                                "server.ssl.bundle", "test-server",
                                "server.ssl.enabled-protocols", "TLSv1.3,TLSv1.2",
                                "spring.ssl.bundle.jks.test-server.keystore.location", "file:" + KEYSTORE,
                                "spring.ssl.bundle.jks.test-server.keystore.password", PASSWORD,
                                "spring.ssl.bundle.jks.test-server.keystore.type", "PKCS12")));
    }

    /** Whether this test run has made its certificate: a new one each run, so it never expires mid-use. */
    private static boolean created;

    private static synchronized void createCertificate() {
        if (created) {
            return;
        }
        try {
            Files.createDirectories(DIRECTORY);
            Files.deleteIfExists(KEYSTORE);
            Files.deleteIfExists(CERTIFICATE);
            keytool(
                    "-genkeypair",
                    "-alias",
                    "server",
                    "-keyalg",
                    "EC",
                    "-groupname",
                    "secp256r1",
                    "-dname",
                    "CN=localhost",
                    "-ext",
                    "SAN=dns:localhost,ip:127.0.0.1",
                    "-validity",
                    "2",
                    "-storetype",
                    "PKCS12",
                    "-keystore",
                    KEYSTORE.toString(),
                    "-storepass",
                    PASSWORD);
            keytool(
                    "-exportcert",
                    "-rfc",
                    "-alias",
                    "server",
                    "-keystore",
                    KEYSTORE.toString(),
                    "-storepass",
                    PASSWORD,
                    "-file",
                    CERTIFICATE.toString());
            created = true;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create the test certificate", ex);
        }
    }

    private static void keytool(String... arguments) throws IOException {
        Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
        List<String> command = new java.util.ArrayList<>(List.of(keytool.toString()));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        try {
            String output = new String(process.getInputStream().readAllBytes());
            if (process.waitFor() != 0) {
                throw new IllegalStateException("keytool failed: " + output);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
