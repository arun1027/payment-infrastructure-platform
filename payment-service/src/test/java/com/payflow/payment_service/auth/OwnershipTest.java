package com.payflow.payment_service.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OwnershipTest {
    @Container @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16");

    @Value("${local.server.port}") int port;
    final HttpClient http = HttpClient.newHttpClient();

    HttpResponse<String> call(String method, String path, String token, String json) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString());
        if (token != null) b.header("Authorization", "Bearer " + token);
        b.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    String extract(String body, String field) {
        var m = Pattern.compile("\"" + field + "\":\"([^\"]+)\"").matcher(body);
        assertThat(m.find()).as(body).isTrue();
        return m.group(1);
    }

    String tokenFor(String email) throws Exception {
        String creds = "{\"email\":\"" + email + "\",\"password\":\"password123\"}";
        call("POST", "/v1/auth/register", null, creds);
        return extract(call("POST", "/v1/auth/login", null, creds).body(), "accessToken");
    }

    @Test
    void userCannotTouchAnotherUsersAccount() throws Exception {
        String alice = tokenFor("alice@example.com");
        String bob = tokenFor("bob@example.com");

        var created = call("POST", "/v1/accounts", alice, "{\"ownerName\":\"Alice\",\"currency\":\"USD\"}");
        assertThat(created.statusCode()).isEqualTo(201);
        String aliceAcct = extract(created.body(), "id");
        var bobAcct = extract(call("POST", "/v1/accounts", bob,
            "{\"ownerName\":\"Bob\",\"currency\":\"USD\"}").body(), "id");

        assertThat(call("GET", "/v1/accounts/" + aliceAcct, alice, null).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/v1/accounts/" + aliceAcct, bob, null).statusCode()).isEqualTo(404);
        assertThat(call("GET", "/v1/accounts/" + aliceAcct, null, null).statusCode()).isEqualTo(401);

        String steal = "{\"fromAccountId\":\"" + aliceAcct + "\",\"toAccountId\":\"" + bobAcct + "\",\"amount\":100}";
        assertThat(call("POST", "/v1/transfers", bob, steal).statusCode()).isEqualTo(404);
        assertThat(call("GET", "/v1/admin/reconciliation", alice, null).statusCode()).isEqualTo(403);
    }
}
