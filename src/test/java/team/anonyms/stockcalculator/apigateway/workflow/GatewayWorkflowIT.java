package team.anonyms.stockcalculator.apigateway.workflow;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(value = WorkflowResource.class, restrictToAnnotatedClass = true)
class GatewayWorkflowIT {
    private static final String API = "/api/v1";
    private static final String PASSWORD = "test-password";
    private static final String ISIN = "RU000A1038V6";

    @Test
    void calculatesThroughKafkaAndRevokesSessionsAcrossServices() throws InterruptedException {
        given().get(API + "/auth/me").then().statusCode(401);
        register("owner");
        register("other");
        String current = login("owner");
        String previous = login("owner");
        String other = login("other");

        session(current).get("/admin/allowed-email").then().statusCode(403);
        session(current).body(Map.of("currentPassword", PASSWORD, "newPassword", "updated-password"))
                .put("/auth/password").then().statusCode(200);
        session(previous).get("/auth/me").then().statusCode(401);
        session(current).get("/auth/me").then().statusCode(200).body("email", equalTo("owner@example.org"));

        session(current).get("/instrument/" + ISIN).then().statusCode(200).body("secId", equalTo("SU26238RMFS4"));
        String scenario = createScenario(current);
        session(other).get(resultPath(scenario)).then().statusCode(403);

        String trade = createTrade(current, scenario, ISIN);
        calculate(current, trade);
        JsonPath result = awaitTrade(current, scenario, trade, "CALCULATED");
        String metric = "hypotheticalTradeResults[0].calculatedRiskMetric";
        assertEquals("DV01", result.getString(metric + ".type"));
        assertEquals(-0.595334, result.getDouble(metric + ".calculatedRiskMetric"), 1e-6);
        assertEquals(1001.56, result.getDouble(metric + ".riskMetricResultDetails.fairValueInRubles"), 1e-6);
        String snapshot = result.getString("hypotheticalTradeResults[0].instrumentSnapshotId");
        session(current).get("/snapshot/" + snapshot).then().statusCode(200).body("isin", equalTo(ISIN));

        calculate(current, trade);
        JsonPath repeated = awaitTrade(current, scenario, trade, "CALCULATED");
        assertEquals(1, repeated.getList("hypotheticalTradeResults").size());
        assertEquals(snapshot, repeated.getString("hypotheticalTradeResults[0].instrumentSnapshotId"));
        assertEquals(-0.595334, repeated.getDouble(metric + ".calculatedRiskMetric"), 1e-6);

        String missing = createTrade(current, scenario, "US0378331005");
        calculate(current, missing);
        JsonPath failure = awaitTrade(current, scenario, missing, "FAILED");
        assertTrue(failure.getString("calculationError").contains("US0378331005 is not found on MOEX"));
        assertTrue(failure.getList("hypotheticalTradeResults").isEmpty());

        String slow = createTrade(current, scenario, "RU000A10DQA8");
        calculate(current, slow);
        JsonPath timeout = awaitTrade(current, scenario, slow, "FAILED");
        assertTrue(timeout.getString("calculationError").contains("no response in 2000 ms"));
        assertTrue(timeout.getList("hypotheticalTradeResults").isEmpty());
        session(other).get(resultPath(scenario)).then().statusCode(403);

        session(current).post("/auth/logout").then().statusCode(200);
        session(current).get("/auth/me").then().statusCode(401);
        session(current).get("/scenario").then().statusCode(401);
        session(other).get("/auth/me").then().statusCode(200).body("email", equalTo("other@example.org"));
    }

    private static RequestSpecification session(String cookie) {
        return given().basePath(API).cookie("session", cookie).contentType(ContentType.JSON);
    }

    private static RequestSpecification credentials(String name) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("email", name + "@example.org", "password", PASSWORD));
    }

    private static void register(String name) {
        credentials(name).post(API + "/auth/registration").then().statusCode(201);
    }

    private static String login(String name) {
        return credentials(name).post(API + "/auth/login").then().statusCode(200)
                .header("Set-Cookie", allOf(containsString("HttpOnly"), containsString("Secure")))
                .extract().cookie("session");
    }

    private static String createScenario(String cookie) {
        String name = "Scenario " + UUID.randomUUID();
        session(cookie).body(Map.of("name", name, "hypotheticalTrades", List.of()))
                .post("/scenario").then().statusCode(201);
        return session(cookie).get("/scenario").then().statusCode(200)
                .body("[0].name", equalTo(name)).extract().path("[0].id");
    }

    private static String createTrade(String cookie, String scenario, String isin) {
        session(cookie).queryParam("scenarioId", scenario)
                .body(Map.of("isin", isin, "positionSize", 2, "riskMetrics", List.of("DV01")))
                .post("/hypothetical-trade").then().statusCode(201);

        return session(cookie).queryParam("scenarioId", scenario).get("/hypothetical-trade")
                .then().statusCode(200).extract().jsonPath().param("code", isin)
                .getString("find { it.isin == code }.id");
    }

    private static void calculate(String cookie, String trade) {
        assertDoesNotThrow(() -> UUID.fromString(trade));
        session(cookie).body("\"" + trade + "\"").post("/calculator/hypotheticalTrade").then().statusCode(202);
    }

    private static JsonPath awaitTrade(String cookie, String scenario, String trade, String expected)
            throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(45).toNanos();
        String body;
        do {
            body = session(cookie).get(resultPath(scenario)).then().statusCode(200).extract().asString();
            JsonPath response = JsonPath.from(body).param("id", trade);
            String selector = "scenarioRiskMetrics.find { it.hypotheticalTradeId == id }";
            String state = response.getString(selector + ".calculationStatus");
            if ("CALCULATED".equals(state) || "FAILED".equals(state)) {
                assertEquals(expected, state, body);
                assertEquals("CALCULATED", response.getString("status"), body);
                return response.setRootPath(selector);
            }
            Thread.sleep(200);
        } while (System.nanoTime() < deadline);
        return fail("Calculation did not finish: " + body);
    }

    private static String resultPath(String scenario) {
        return "/calculator/result/risk-metric/scenario/" + scenario;
    }
}
