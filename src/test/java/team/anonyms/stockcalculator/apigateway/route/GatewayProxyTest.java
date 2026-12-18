package team.anonyms.stockcalculator.apigateway.route;

import io.quarkus.test.InjectMock;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import team.anonyms.stockcalculator.apigateway.session.SessionResolver;

import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.anyString;

@QuarkusTest
@QuarkusTestResource(value = EchoServiceResource.class, restrictToAnnotatedClass = true)
class GatewayProxyTest {
    private static final String SESSION_ID = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    private static final String SESSION_ID_WITH_REDIS_FAILURE = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final UUID USER_ID = UUID.fromString("16fd2706-8baf-433b-82eb-8c7fada847da");
    private static final String FORGED_USER_ID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301";
    private static final String FORGED_SESSION_ID = "9b2e2b4c-0a8e-4c55-8f0e-2f6b3c1d7a90";

    @InjectMock
    SessionResolver sessionResolver;

    @BeforeEach
    void mockSessions() {
        Mockito.when(sessionResolver.findUserId(anyString())).thenReturn(Uni.createFrom().nullItem());
        Mockito.when(sessionResolver.findUserId(SESSION_ID)).thenReturn(Uni.createFrom().item(USER_ID));
        Mockito.when(sessionResolver.findUserId(SESSION_ID_WITH_REDIS_FAILURE))
                .thenReturn(Uni.createFrom().failure(new IllegalStateException("Redis is down")));
    }

    @Test
    void healthIsAnsweredByGateway() {
        given().when().get("/api/v1/health").then().statusCode(200);
    }

    @Test
    void sessionUserIsSentInsteadOfForgedHeader() {
        given()
                .cookie("session", SESSION_ID)
                .header("X-User-Id", FORGED_USER_ID)
                .header("X-Session-Id", FORGED_SESSION_ID)
                .when()
                .get("/api/v1/scenario?page=1&size=2")
                .then()
                .statusCode(200)
                .body("method", equalTo("GET"))
                .body("uri", equalTo("/api/v1/scenario?page=1&size=2"))
                .body("headers.'x-user-id'", equalTo(USER_ID.toString()))
                // Only the auth service gets the session ID
                .body("headers", not(hasKey("x-session-id")))
                .body("headers", not(hasKey("cookie")))
                .body("headers.'x-forwarded-for'", notNullValue())
                .body("headers.'x-forwarded-proto'", equalTo("http"));
    }

    @Test
    void publicRouteIsProxiedWithoutSessionAndForgedHeader() {
        given()
                .header("X-User-Id", FORGED_USER_ID)
                .header("X-Session-Id", FORGED_SESSION_ID)
                .contentType(ContentType.JSON)
                .body("{\"email\":\"user@example.com\",\"password\":\"password123\"}")
                .when()
                .post("/api/v1/auth/login")
                .then()
                .statusCode(200)
                .header("Set-Cookie", equalTo(EchoServiceResource.SESSION_COOKIE_OF_LOGIN))
                .body("method", equalTo("POST"))
                .body("uri", equalTo("/api/v1/auth"))
                .body("body", equalTo("{\"email\":\"user@example.com\",\"password\":\"password123\"}"))
                .body("headers", not(hasKey("x-user-id")))
                .body("headers", not(hasKey("x-session-id")));
    }

    @Test
    void authServiceGetsSessionIdOfCookieForLogoutAndPasswordChange() {
        given()
                .cookie("session", SESSION_ID)
                .header("X-Session-Id", FORGED_SESSION_ID)
                .when()
                .post("/api/v1/auth/logout")
                .then()
                .statusCode(200)
                .body("method", equalTo("POST"))
                .body("uri", equalTo("/api/v1/auth/logout"))
                .body("headers.'x-user-id'", equalTo(USER_ID.toString()))
                .body("headers.'x-session-id'", equalTo(SESSION_ID));

        String passwords = "{\"currentPassword\":\"password123\",\"newPassword\":\"password456\"}";
        given()
                .cookie("session", SESSION_ID)
                .contentType(ContentType.JSON)
                .body(passwords)
                .when()
                .put("/api/v1/auth/password")
                .then()
                .statusCode(200)
                .body("method", equalTo("PUT"))
                .body("uri", equalTo("/api/v1/user/password"))
                .body("body", equalTo(passwords))
                .body("headers.'x-user-id'", equalTo(USER_ID.toString()))
                .body("headers.'x-session-id'", equalTo(SESSION_ID));

        given().when().post("/api/v1/auth/logout").then().statusCode(401);
        given().contentType(ContentType.JSON).body(passwords).when().put("/api/v1/auth/password").then().statusCode(401);
    }

    @Test
    void pathsOfAuthServiceUsedByFrontendAreRewritten() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/auth/me")
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/user"))
                .body("headers.'x-user-id'", equalTo(USER_ID.toString()));

        given()
                .contentType(ContentType.JSON)
                .body("{\"email\":\"user@example.com\",\"password\":\"password123\"}")
                .when()
                .post("/api/v1/auth/registration")
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/user"));
    }

    @Test
    void endpointsOfAdministratorsKeepTheirPathsAndRequireSession() {
        given().when().get("/api/v1/admin/allowed-email").then().statusCode(401);

        given()
                .cookie("session", SESSION_ID)
                .when()
                .delete("/api/v1/admin/allowed-email/" + USER_ID)
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/admin/allowed-email/" + USER_ID))
                .body("headers.'x-user-id'", equalTo(USER_ID.toString()));
    }

    @Test
    void verificationAndChangeOfEmailAreNotRoutedAnyMore() {
        given().cookie("session", SESSION_ID).when().put("/api/v1/auth/email").then().statusCode(404);
        given().cookie("session", SESSION_ID).body("123456").when().post("/api/v1/auth/verify").then().statusCode(404);
        given().cookie("session", SESSION_ID).when().post("/api/v1/auth/send-email-code").then().statusCode(404);
        given().cookie("session", SESSION_ID).when().post("/api/v1/verification/email").then().statusCode(404);
    }

    @Test
    void pathsOfAuthServiceRequireSessionExceptLoginAndRegistration() {
        given().when().get("/api/v1/user").then().statusCode(401);

        given()
                .contentType(ContentType.JSON)
                .body("{}")
                .when()
                .post("/api/v1/user")
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/user"));
    }

    @Test
    void pathOfHypotheticalTradeCalculationIsRewritten() {
        String hypotheticalTradeId = "\"" + UUID.randomUUID() + "\"";

        given()
                .cookie("session", SESSION_ID)
                .contentType(ContentType.JSON)
                .body(hypotheticalTradeId)
                .when()
                .post("/api/v1/calculator/hypotheticalTrade")
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/calculator/hypothetical-trade"))
                .body("body", equalTo(hypotheticalTradeId));
    }

    @Test
    void endpointsOfRiskServiceKeepTheirPaths() {
        UUID scenarioId = UUID.randomUUID();

        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/calculator/result/risk-metric/scenario/" + scenarioId)
                .then()
                .statusCode(200)
                .body("uri", equalTo("/api/v1/calculator/result/risk-metric/scenario/" + scenarioId));

        given()
                .cookie("session", SESSION_ID)
                .contentType(ContentType.JSON)
                .body("[\"DV01\"]")
                .when()
                .put("/api/v1/risk-metric?hypotheticalTradeId=" + scenarioId)
                .then()
                .statusCode(200)
                .body("method", equalTo("PUT"))
                .body("uri", equalTo("/api/v1/risk-metric?hypotheticalTradeId=" + scenarioId));
    }

    @Test
    void requestWithoutSessionIsRejected() {
        given()
                .when()
                .get("/api/v1/scenario")
                .then()
                .statusCode(401)
                .contentType(ContentType.JSON)
                .body("message", equalTo("Value of session cookie is null"))
                .body("probableSolution", notNullValue());
    }

    @Test
    void requestWithMalformedOrExpiredSessionIsRejected() {
        given()
                .cookie("session", "not-a-session")
                .when()
                .get("/api/v1/scenario")
                .then()
                .statusCode(401)
                .body("message", equalTo("Session is not valid. It has never existed or has expired recently"));

        given()
                .cookie("session", UUID.randomUUID().toString())
                .when()
                .get("/api/v1/scenario")
                .then()
                .statusCode(401)
                .body("message", equalTo("Session is not valid. It has never existed or has expired recently"));
    }

    @Test
    void requestIsRejectedIfSessionsCannotBeChecked() {
        given()
                .cookie("session", SESSION_ID_WITH_REDIS_FAILURE)
                .when()
                .get("/api/v1/scenario")
                .then()
                .statusCode(503)
                .body("message", equalTo("Session cannot be checked now"));
    }

    @Test
    void unavailableServiceIsReportedAsBadGateway() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/snapshot/" + UUID.randomUUID())
                .then()
                .statusCode(502)
                .contentType(ContentType.JSON)
                .body("message", equalTo("Service is unavailable; service=parsing-service"));
    }

    @Test
    void checkOfBondIsRoutedToParsingService() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/instrument/RU000A1038V6")
                .then()
                .statusCode(502)
                .contentType(ContentType.JSON)
                .body("message", equalTo("Service is unavailable; service=parsing-service"));
    }

    @Test
    void requestWithoutRouteIsNotFound() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/unknown")
                .then()
                .statusCode(404)
                .body("message", equalTo("No route for the request; method=GET; path=/api/v1/unknown"));

        // Only POST is routed for the login
        given().when().get("/api/v1/auth/login").then().statusCode(404);

        // Not a path under /api/v1/scenario
        given().cookie("session", SESSION_ID).when().get("/api/v1/scenarios").then().statusCode(404);
    }

    @Test
    void requestOutsideApiWithoutRouteIsNotFoundAsJson() {
        given()
                .header("Accept", "text/html")
                .when()
                .get("/")
                .then()
                .statusCode(404)
                .contentType(ContentType.JSON)
                .body("message", equalTo("No route for the request; method=GET; path=/"));
    }

    @Test
    void errorOfServiceWithoutJsonIsReplacedWithJson() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/scenario/html-error")
                .then()
                .statusCode(500)
                .contentType(ContentType.JSON)
                .body("message", equalTo(
                        "Service has failed to handle the request; status=500; method=GET; "
                                + "path=/api/v1/scenario/html-error; service=risk-service"
                ))
                .body("probableSolution", notNullValue());

        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/scenario/empty-error")
                .then()
                .statusCode(405)
                .contentType(ContentType.JSON)
                .header("Allow", equalTo("POST"))
                .body("message", equalTo(
                        "Method is not allowed for the path; method=GET; path=/api/v1/scenario/empty-error; "
                                + "service=risk-service"
                ));

        // The connection whose HTML body has been discarded is reused
        given().cookie("session", SESSION_ID).when().get("/api/v1/scenario").then().statusCode(200);
    }

    @Test
    void jsonErrorOfServiceIsSentAsItIs() {
        given()
                .cookie("session", SESSION_ID)
                .when()
                .get("/api/v1/scenario/json-error")
                .then()
                .statusCode(404)
                .body(equalTo(EchoServiceResource.JSON_ERROR));
    }

    @Test
    void corsPreflightOfFrontendIsAllowed() {
        given()
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .when()
                .options("/api/v1/scenario")
                .then()
                .statusCode(200)
                .header("Access-Control-Allow-Origin", equalTo("http://localhost:5173"))
                .header("Access-Control-Allow-Credentials", equalTo("true"));
    }
}
