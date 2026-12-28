package team.anonyms.stockcalculator.apigateway.route;

import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@QuarkusTest
@QuarkusTestResource(value = RedisGatewayResource.class, restrictToAnnotatedClass = true)
class SessionGatewayIntegrationTest {
    @Inject RedisDataSource redis;
    @TestHTTPResource("/api/v1/scenario/interrupted") URI interruptedStream;

    private final String session = UUID.randomUUID().toString();
    private final UUID user = UUID.randomUUID();

    @BeforeEach
    void login() {
        redis.value(UUID.class).setex(session, 60, user);
    }

    @AfterEach
    void logout() {
        redis.key().del(session);
    }

    @ParameterizedTest
    @ValueSource(strings = {"auth-service", "risk-service", "parsing-service"})
    void publicApiDescriptionsAreRewrittenWithoutPropagatingCredentials(String service) {
        given().header("X-User-Id", user).cookie("session", session)
                .when().get("/api/v1/docs/" + service)
                .then().statusCode(200)
                .body("uri", equalTo("/q/openapi"))
                .body("headers", not(hasKey("x-user-id")))
                .body("headers", not(hasKey("cookie")));
    }

    @ParameterizedTest
    @CsvSource({
            "GET, snapshot/currency?currency=USD",
            "GET, snapshot/abc/currency",
            "GET, instrument/RU000A1038V6",
            "GET, hypothetical-trade?scenarioId=abc",
            "DELETE, scenario/abc",
            "POST, calculator/scenario",
            "PUT, risk-metric"
    })
    void protectsRouteAndForwardsOnlyResolvedIdentity(String method, String path) {
        String uri = "/api/v1/" + path;
        given().when().request(method, uri).then().statusCode(401);

        given().cookie("session", session)
                .header("X-User-Id", UUID.randomUUID())
                .header("X-Session-Id", UUID.randomUUID())
                .when().request(method, uri)
                .then().statusCode(200)
                .body("method", equalTo(method))
                .body("uri", equalTo(uri))
                .body("headers.'x-user-id'", equalTo(user.toString()))
                .body("headers", not(hasKey("x-session-id")))
                .body("headers", not(hasKey("cookie")));
    }

    @Test
    void sessionDisappearsWhenRedisExpiresTheKey() throws InterruptedException {
        given().cookie("session", session).get("/api/v1/auth/me").then().statusCode(200);
        redis.key().expire(session, 1);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (redis.value(UUID.class).get(session) != null && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertNull(redis.value(UUID.class).get(session));
        given().cookie("session", session).get("/api/v1/auth/me").then().statusCode(401);
    }

    @Test
    void preservesForwardingChainFromReverseProxy() {
        given().cookie("session", session)
                .header("X-Forwarded-For", "192.0.2.1")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "example.org")
                .get("/api/v1/auth/me").then().statusCode(200)
                .body("headers.'x-forwarded-for'", startsWith("192.0.2.1, "))
                .body("headers.'x-forwarded-proto'", equalTo("https"))
                .body("headers.'x-forwarded-host'", equalTo("example.org"));
    }

    @Test
    void preservesProblemJsonAndOmitsBodyForHead() {
        given().cookie("session", session).get("/api/v1/scenario/problem")
                .then().statusCode(422).contentType(startsWith("application/problem+json"))
                .body(equalTo(EchoServiceResource.JSON_ERROR));
        given().cookie("session", session).head("/api/v1/scenario/html-error")
                .then().statusCode(500).body(isEmptyString());
    }

    @Test
    void interruptedResponseCannotBeMistakenForACompletePayload() throws Exception {
        var request = HttpRequest.newBuilder(interruptedStream)
                .header("Cookie", "session=" + session).timeout(Duration.ofSeconds(8)).build();

        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = response.body()) {
                assertEquals(200, response.statusCode());
                assertEquals("partial", new String(body.readNBytes(7), StandardCharsets.UTF_8));
                assertThrows(IOException.class, body::readAllBytes);
            }
        }

        given().cookie("session", session).get("/api/v1/scenario").then().statusCode(200);
    }

    @Test
    void mapsUpstreamTimeoutToGatewayTimeout() {
        given().cookie("session", session).get("/api/v1/scenario/no-response")
                .then().statusCode(504).contentType(ContentType.JSON)
                .body("message", containsString("risk-service"))
                .body("probableSolution", not(emptyOrNullString()));
    }
}
