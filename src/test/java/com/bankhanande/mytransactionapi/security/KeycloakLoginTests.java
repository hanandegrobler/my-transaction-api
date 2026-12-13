package com.bankhanande.mytransactionapi.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankhanande.mytransactionapi.IntegrationTest;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Real tokens from the test Keycloak, which imports keycloak/my-transaction-api-realm.json. Checks that the realm and
 * the API fit together: audience, roles, the client_number claim, and both ways of getting a token.
 */
@IntegrationTest
class KeycloakLoginTests {

    /** Registered for the transactions-web client. Keycloak redirects here with the code; nothing needs to answer. */
    private static final String REDIRECT_URI = "https://localhost:8443/swagger-ui/oauth2-redirect.html";

    private static final Pattern LOGIN_FORM = Pattern.compile("action=\"([^\"]*login-actions/authenticate[^\"]*)\"");

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"access_token\"\\s*:\\s*\"([^\"]+)\"");

    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    String issuer;

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void aCustomerLogsInAndReadsOnlyTheirOwnClient() throws Exception {
        String token = logIn("customer1", "customer1");

        assertThat(claims(token))
                .contains("\"client_number\":\"10000001\"")
                .contains("\"transactions-api\"")
                .contains("\"customer\"");
        call("/api/clients/10000001/summary", token).andExpect(status().isOk());
        call("/api/clients/10000002/summary", token).andExpect(status().isForbidden());
        call("/api/insights/uncategorised", token).andExpect(status().isForbidden());
    }

    @Test
    void aRulesAdminLogsInAndReadsTheUncategorisedReport() throws Exception {
        String token = logIn("admin1", "admin1");

        call("/api/insights/uncategorised", token).andExpect(status().isOk());
        call("/api/clients/10000002/summary", token).andExpect(status().isOk());
    }

    @Test
    void anotherSystemGetsATokenWithClientCredentials() throws Exception {
        String token = token(Map.of(
                "grant_type", "client_credentials",
                "client_id", "transactions-system",
                "client_secret", "local-only-secret"));

        call("/api/clients/10000002/summary", token).andExpect(status().isOk());
        call("/api/insights/uncategorised", token).andExpect(status().isForbidden());
    }

    @Test
    void refusesATokenThatHasBeenTamperedWith() throws Exception {
        String token = logIn("support1", "support1");
        call("/api/clients/10000002/summary", token).andExpect(status().isOk());

        // Flip one bit of the signature's first byte. (Changing the token's last character isn't enough: in base64url
        // its low bits can be padding the decoder ignores, leaving the signature, and so the token, still valid.)
        int dot = token.lastIndexOf('.');
        byte[] signature = Base64.getUrlDecoder().decode(token.substring(dot + 1));
        signature[0] ^= 1;
        String tampered = token.substring(0, dot + 1)
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        call("/api/clients/10000002/summary", tampered).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesAWrongPassword() throws Exception {
        assertThat(loginResponse("customer1", "wrong").statusCode()).isEqualTo(200);
    }

    private ResultActions call(String path, String token) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    /**
     * Logs in as a browser would: opens Keycloak's login page, posts the form, takes the code from the redirect and
     * swaps it for a token. PKCE: only whoever started the login (and so knows the verifier) can swap the code.
     */
    private String logIn(String username, String password) throws Exception {
        HttpResponse<String> redirect = loginResponse(username, password);
        assertThat(redirect.statusCode()).as("redirect after logging in").isEqualTo(302);
        String location = redirect.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith(REDIRECT_URI);
        String code = query(URI.create(location).getRawQuery()).get("code");
        return token(Map.of(
                "grant_type", "authorization_code",
                "client_id", "transactions-web",
                "code", code,
                "redirect_uri", REDIRECT_URI,
                "code_verifier", verifier));
    }

    private final HttpClient http =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private final String verifier = randomVerifier();

    /** Opens the login page and posts the form: a redirect with a code if the password is right, the page again if not. */
    private HttpResponse<String> loginResponse(String username, String password) throws Exception {
        String challenge = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String authorize = issuer + "/protocol/openid-connect/auth?"
                + form(Map.of(
                        "client_id", "transactions-web",
                        "response_type", "code",
                        "scope", "openid",
                        "redirect_uri", REDIRECT_URI,
                        "state", "test",
                        "code_challenge", challenge,
                        "code_challenge_method", "S256"));
        HttpResponse<String> page =
                http.send(HttpRequest.newBuilder(URI.create(authorize)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(page.statusCode()).as("login page").isEqualTo(200);
        Matcher action = LOGIN_FORM.matcher(page.body());
        assertThat(action.find()).as("login form on the page").isTrue();
        return http.send(
                HttpRequest.newBuilder(URI.create(action.group(1).replace("&amp;", "&")))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        // Keycloak marks its login cookies Secure, which HttpClient's cookie store won't send over
                        // plain
                        // HTTP. Browsers do send them to localhost, so pass them on by hand
                        .header("Cookie", cookies(page))
                        .POST(HttpRequest.BodyPublishers.ofString(
                                form(Map.of("username", username, "password", password, "credentialId", ""))))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String token(Map<String, String> parameters) throws Exception {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create(issuer + "/protocol/openid-connect/token"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form(parameters)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode())
                .as("token response: %s", response.body())
                .isEqualTo(200);
        Matcher token = ACCESS_TOKEN.matcher(response.body());
        assertThat(token.find()).isTrue();
        return token.group(1);
    }

    /** The cookies a response set, as a Cookie header. */
    private static String cookies(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .map(cookie -> cookie.split(";", 2)[0])
                .collect(Collectors.joining("; "));
    }

    /** The token's claims as JSON (the middle part of the JWT). */
    private static String claims(String token) {
        return new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
    }

    private static String form(Map<String, String> parameters) {
        return parameters.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static Map<String, String> query(String query) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            values.put(parts[0], parts.length > 1 ? java.net.URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        return values;
    }

    private static String randomVerifier() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
