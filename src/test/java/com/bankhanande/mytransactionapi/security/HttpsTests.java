package com.bankhanande.mytransactionapi.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankhanande.mytransactionapi.IntegrationTest;
import com.bankhanande.mytransactionapi.TestTlsInitializer;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The app is served over HTTPS only, with TLS 1.3 or 1.2, through a real server (not MockMvc). */
@IntegrationTest
class HttpsTests {

    @LocalServerPort
    int port;

    @Test
    void answersOverTls13ToAClientThatTrustsItsCertificate() throws Exception {
        HttpResponse<String> response = get(trustingClient(null), "https", "/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.sslSession()).map(SSLSession::getProtocol).contains("TLSv1.3");
    }

    @Test
    void stillAcceptsTls12() throws Exception {
        HttpResponse<String> response = get(trustingClient("TLSv1.2"), "https", "/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.sslSession()).map(SSLSession::getProtocol).contains("TLSv1.2");
    }

    @Test
    void appliesTheAccessRulesOverHttps() throws Exception {
        assertThat(get(trustingClient(null), "https", "/api/categories").statusCode())
                .isEqualTo(401);
    }

    @Test
    void isRefusedByAClientThatDoesNotTrustItsCertificate() {
        assertThatThrownBy(() -> get(HttpClient.newHttpClient(), "https", "/actuator/health"))
                .isInstanceOf(SSLHandshakeException.class);
    }

    @Test
    void doesNotServePlainHttp() throws Exception {
        try {
            // Tomcat answers plain HTTP on a TLS port with 400 "This combination of host and port requires TLS"
            assertThat(get(HttpClient.newHttpClient(), "http", "/actuator/health")
                            .statusCode())
                    .isEqualTo(400);
        } catch (IOException ex) {
            // Or the connection is closed: either way, nothing is served
        }
    }

    private HttpResponse<String> get(HttpClient client, String scheme, String path) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(scheme + "://localhost:" + port + path))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** A client that trusts the test certificate, using only the given TLS version if one is given. */
    private static HttpClient trustingClient(String protocol) throws Exception {
        KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
        trusted.load(null, null);
        try (InputStream certificate = Files.newInputStream(TestTlsInitializer.CERTIFICATE)) {
            trusted.setCertificateEntry(
                    "server", CertificateFactory.getInstance("X.509").generateCertificate(certificate));
        }
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trust.getTrustManagers(), null);
        HttpClient.Builder builder = HttpClient.newBuilder().sslContext(context);
        if (protocol != null) {
            builder.sslParameters(new SSLParameters(null, new String[] {protocol}));
        }
        return builder.build();
    }
}
